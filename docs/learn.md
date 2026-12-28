# Learn Finance Manager

[Инженерные решения Finance Manager (RU)](learn.ru.md) · Six short articles on transaction boundaries, offline-first sync, token refresh, MVVM, module contracts and Gradle plugins.

Follow a transaction from a screen to durable storage. The linked guides give the full implementation details in Russian.

## 1. Find a screen

Open the [navigation gallery](https://iliavoskoboinikov.github.io/Finance-Manager/), pick a destination and locate its key in the feature's `api` module. The key is serializable so Navigation 3 can restore the back stack. The feature registers the entry in `impl`. The app collects the registrations through Hilt.

To add a feature, follow the [module checklist](../.agents/skills/new-module/SKILL.md), register both modules in [settings](../settings.gradle.kts) and wire them into [app](../app/build.gradle.kts). Add a state-driven screen and a preview. Annotate its destination, edges and preview, run `./gradlew navDump`, inspect the baseline changes and run `./gradlew navCheck`. A static edge documents an intended transition. Exercise back and process restoration on a device.

Read [module boundaries](modularization.md), [Navigation 3](navigation3.md) and [graph generation](nav-graph.md).

## 2. Follow a write

Start with TransactionRepositoryImpl in [core/data](../core/data). A local identifier lets a new row exist before the server assigns an ID. Room feeds the UI while offline. For synchronized writes, keep the mutation and its Outbox entry in one transaction. Trigger synchronization after commit. A lost response can mean the server applied the request. Before retrying, examine the operation's identity and read-back rules. Test ambiguous responses as well as successful ones.

For a new repository, define the contract and DomainResult in [core/domain](../core/domain), implement the mapping in core/data and bind the implementation through DI. Keep DTOs and entities out of the contract. Add a test for rollback when enqueue fails and one for cancellation during a suspended call. Run `./gradlew :core:data:testDebugUnitTest`.

Read [Outbox](outbox.md), [idempotency](idempotency.md), [post-commit sync](post-commit-sync.md) and [sync scheduling](synchronization.md).

## 3. Understand locking

SQLCipher encrypts the database. L0 stores the database key alongside the database, L1 wraps it using Android Keystore and L2 additionally requires user unlock. Background synchronization cannot open a locked L2 database. Acquire a temporary lease with `DatabaseHolder.withDatabase` for one operation. Use `observe` for a flow that must reconnect after unlocking. Bind a network operation that writes back later to the original data generation to prevent stale writes after logout.

Read [key management](encryption.md) and [database rules](agents/database.md). Run SQLCipher and Keystore tests on Android.

## 4. Change a build rule

Inspect [convention plugins](../build-logic/convention/src/main/kotlin) and their [registrations](../build-logic/convention/build.gradle.kts). Register the plugin ID and implementation class, add the alias to the [catalog](../gradle/libs.versions.toml) and apply it in a small consumer first. Test the rule against an allowed and a forbidden dependency. Run `./gradlew :app:assertModuleGraph :konsist:test aalekhCheck`.

[CI](ci-cd.md) checks the graph, tests, coverage and static analysis. Release branches invoke the full quality gate before publishing. See [testing](testing.md), [commands](commands.md) and [first issues](first-issues.md).

## Decision records for the existing design

| Decision | Alternative considered here | Consequence |
|---|---|---|
| Separate API and implementation | Direct feature implementation dependencies | Callers can navigate using a public key. Assembly requires explicit registration. |
| Room as the local source of truth | Populate screens directly from network responses | Reads survive outages. Schema upgrades and reconciliation need tests. |
| Feature-owned Navigation 3 entries | One central list of all screens | Changes stay local. The generated graph must be kept current. |
| Durable Outbox | Send requests directly from the UI | Work survives interruption. Ordering, duplicate delivery and ownership changes need explicit handling. |
