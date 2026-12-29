# Learn Finance Manager

**English** · [Русский](learn.ru.md)

Six short articles for Android students and a practical guide.

## Architecture. Who owns data integrity?

The account repository can change a balance and the transaction repository can save an expense.
Both may work correctly, yet a failure between calls can leave a reduced balance with no expense record.

In Finance Manager **the use case defines the transaction boundary**. The [transaction creation use case][CreateTransactionAndUpdateAccountUseCaseImpl] combines both repositories through `TransactionRunner`. [RoomTransactionRunner] handles the details. A repository that opens a transaction through the same mechanism joins the outer transaction. No intermediate commit occurs.

Kotlin treats `DomainResult.Failure` as a normal return value. Room could finish the block normally and commit earlier changes. [rollbackOnError()][TransactionRunner] therefore turns the failure into an exception inside the transaction. After rollback, the wrapper returns `Failure` again. [Nested transaction tests][RoomTransactionRunnerTest] verify this contract.

## Offline-first. What survives process death?

Room supplies data to the UI. In [TransactionRepositoryImpl], `getByAccountAndPeriod()` returns a local flow and separately starts a server refresh. Reads work offline, at the cost of potentially stale data.

For writes, the timing matters. If an expense is saved before the upload is scheduled in memory, the process can die between these steps. For synchronized data, **the expense and its upload job share a Room transaction**. Jobs live in the [Outbox](outbox.md). Uploads wait [until commit](post-commit-sync.md).

| Interruption | What remains |
|---|---|
| Before commit | Neither the expense nor the job is in the database |
| After commit, before sending | Background sync can pick up the job from the database |
| After server processing, before the response | The client cannot tell whether the change took effect |

The last case requires [idempotency](idempotency.md). In [OutboxEnqueuer], `entityLocalId` identifies the record and `idempotencyKey` identifies the change. Retries reuse the key. A subsequent edit gets a new one. The `Idempotency-Key` header alone cannot guarantee deduplication. The server must recognize repeated keys.

## Authentication. One refresh for several 401 responses

Even on HTTP 200, [AuthRepositoryImpl] checks that both tokens are non-empty. The access token grants API access and the refresh token renews the pair. [AuthInterceptor] adds the access token to `Authorization`. When it expires, several requests may receive 401 at once.

[TokenAuthenticator] passes the original request token to [AuthManager]. Inside `Mutex.withLock`, the manager reads the session again. If another request has refreshed the token, it returns early.

```kotlin
if (authState.accessToken != oldToken) {
    return authState.accessToken
}
```

Within a session, one request can refresh the token while another waits. The second sees the new value and uses it. **A mutex alone would just queue redundant refreshes.** [AuthManagerTest] verifies that the manager returns the updated token without another API call.

A changed token alone does not establish that the user is the same. Retrying after an account switch is a [separate session isolation task](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/333).

## MVVM and Kotlin Flow. Why can a retry do nothing?

In MVVM the screen signals a retry and the ViewModel decides how to reload. [HistoryViewModel] keeps the dates in `StateFlow`. When the network recovers the period is unchanged. Reassigning the same dates emits nothing, so updating them cannot trigger a retry.

Add a third flow to `combine` to count retries. The simplified pipeline looks like this.

```kotlin
combine(startDate, endDate, reloadTrigger) { start, end, _ -> start to end }
    .flatMapLatest { (start, end) -> loadPeriod(start, end) }
```

The counter changes while the dates stay the same. `flatMapLatest` cancels the previous subscription and starts a new one. Operator placement matters. Putting `distinctUntilChanged()` immediately after `combine` would discard identical date pairs and break retries again.

## Modularization. How can screens interact independently of implementation?

Navigation to a transaction needs its type and an optional ID. These form the serializable [TransactionKey] in `api`. The screen, ViewModel and route registration via [TransactionFeatureImpl] stay in `impl`.

Navigation 3 represents a transition as an ordinary Kotlin value. Another feature only depends on the contract and need not know the destination's Compose function. **The key becomes a public contract.** Changing required fields affects both callers and restoration of saved routes.

## Gradle. How can we test an architecture rule?

A single dependency can violate the `api` and `impl` split. For example, a developer adds `implementation(project(":feature:y:impl"))` to `:feature:x:api` to reuse a public implementation class. Compilation alone may succeed.

After project configuration, [CheckConventionsPlugin] infers module types from paths and checks the dependency graph. A forbidden edge fails the build. Module naming is therefore part of the rule.

How do we test the prohibition? A [Gradle TestKit test][CheckConventionsFunctionalTest] builds a temporary project with a deliberately invalid dependency. `buildAndFail()` verifies failure and checking the error message confirms which rule fired. Without the second check, a build script typo could pass the test.

## Practical guide

### 1. Find a screen

Open the [navigation gallery](https://iliavoskoboinikov.github.io/Finance-Manager/), pick a destination and locate its key in the feature's `api` module. The key is serializable so Navigation 3 can restore the back stack. The feature registers the entry in `impl`. The app collects the registrations through Hilt.

To add a feature, follow the [module checklist](../.agents/skills/new-module/SKILL.md), register both modules in [settings](../settings.gradle.kts) and wire them into [app](../app/build.gradle.kts). Add a state-driven screen and a preview. Annotate its destination, edges and preview, run `./gradlew navDump`, inspect the navigation baseline changes and run `./gradlew navCheck`. A static edge documents an intended transition. Exercise back and process restoration on a device.

Read [module boundaries](modularization.md), [Navigation 3](navigation3.md) and [graph generation](nav-graph.md).

### 2. Follow a write

Start with TransactionRepositoryImpl in [core/data](../core/data). A local identifier lets a new row exist before the server assigns an ID. Room feeds the UI while offline. For synchronized writes, keep the mutation and its Outbox entry in one transaction. Trigger synchronization after commit. A lost response can mean the server applied the request. Before retrying, examine the operation's identity and read-back rules. Test ambiguous responses as well as successful ones.

For a new repository, define the contract and DomainResult in [core/domain](../core/domain), implement the mapping in core/data and bind the implementation through DI. Keep DTOs and entities out of the contract. Add a test for rollback when enqueue fails and one for cancellation during a suspended call. Run `./gradlew :core:data:testDebugUnitTest`.

Read [Outbox](outbox.md), [idempotency](idempotency.md), [post-commit sync](post-commit-sync.md) and [sync scheduling](synchronization.md).

### 3. Understand locking

SQLCipher encrypts the database. L0 stores the database key alongside the database, L1 wraps it using Android Keystore and L2 additionally requires user unlock. Background synchronization cannot open a locked L2 database. Acquire a temporary lease with `DatabaseHolder.withDatabase` for one operation. Use `observe` for a flow that must reconnect after unlocking. Bind a network operation that writes back later to the original data generation to prevent stale writes after logout.

Read [key management](encryption.md) and [database rules](agents/database.md). Run SQLCipher and Keystore tests on Android.

### 4. Change a build rule

Inspect [convention plugins](../build-logic/convention/src/main/kotlin) and their [registrations](../build-logic/convention/build.gradle.kts). Register the plugin ID and implementation class, add the alias to the [catalog](../gradle/libs.versions.toml) and apply it in a small consumer first. Test the rule against an allowed and a forbidden dependency. Run `./gradlew :app:assertModuleGraph :konsist:test aalekhCheck`.

[CI](ci-cd.md) checks the graph, tests, coverage and static analysis. Release branches invoke the full quality gate before publishing. See [testing](testing.md), [commands](commands.md) and [first issues](first-issues.md).

## Decision records for the existing design

| Decision | Alternative considered here | Consequence |
|---|---|---|
| Separate API and implementation | Direct feature implementation dependencies | Callers can navigate using a public key. Assembly requires explicit registration. |
| Room as the local source of truth | Populate screens directly from network responses | Reads survive outages. Schema upgrades and reconciliation need tests. |
| Feature-owned Navigation 3 entries | One central list of all screens | Changes stay local. The generated graph must be kept current. |
| Durable Outbox | Send requests directly from the UI | Work survives interruption. Ordering, duplicate delivery and ownership changes need explicit handling. |

[CreateTransactionAndUpdateAccountUseCaseImpl]: ../feature/transaction/impl/src/main/java/soft/divan/financemanager/feature/transaction/impl/domain/usecase/impl/CreateTransactionAndUpdateAccountUseCaseImpl.kt
[RoomTransactionRunner]: ../core/data/src/main/java/soft/divan/financemanager/core/data/transaction/impl/RoomTransactionRunner.kt
[TransactionRunner]: ../core/data/src/main/java/soft/divan/financemanager/core/data/transaction/TransactionRunner.kt
[RoomTransactionRunnerTest]: ../core/data/src/test/java/soft/divan/financemanager/core/data/transaction/impl/RoomTransactionRunnerTest.kt
[TransactionRepositoryImpl]: ../core/data/src/main/java/soft/divan/financemanager/core/data/repository/TransactionRepositoryImpl.kt
[OutboxEnqueuer]: ../core/data/src/main/java/soft/divan/financemanager/core/data/outbox/OutboxEnqueuer.kt
[AuthRepositoryImpl]: ../core/data/src/main/java/soft/divan/financemanager/core/data/repository/AuthRepositoryImpl.kt
[AuthInterceptor]: ../core/network/src/main/java/soft/divan/financemanager/core/network/interceptor/AuthInterceptor.kt
[TokenAuthenticator]: ../core/auth/src/main/java/soft/divan/financemanager/core/auth/data/authenticator/TokenAuthenticator.kt
[AuthManager]: ../core/auth/src/main/java/soft/divan/financemanager/core/auth/data/authenticator/AuthManager.kt
[AuthManagerTest]: ../core/auth/src/test/java/soft/divan/financemanager/core/auth/data/authenticator/AuthManagerTest.kt
[HistoryViewModel]: ../feature/history/impl/src/main/java/soft/divan/financemanager/feature/history/impl/precenter/viewModel/HistoryViewModel.kt
[TransactionKey]: ../feature/transaction/api/src/main/java/soft/divan/financemanager/feature/transaction/api/TransactionKey.kt
[TransactionFeatureImpl]: ../feature/transaction/impl/src/main/java/soft/divan/financemanager/feature/transaction/impl/navigation/TransactionFeatureImpl.kt
[CheckConventionsPlugin]: ../build-logic/convention/src/main/kotlin/CheckConventionsPlugin.kt
[CheckConventionsFunctionalTest]: ../build-logic/convention/src/test/kotlin/CheckConventionsFunctionalTest.kt
