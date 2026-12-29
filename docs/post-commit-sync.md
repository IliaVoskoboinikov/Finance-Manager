# Post-commit synchronization

**English** · [Русский](post-commit-sync.ru.md)

Fire-and-forget network writes initiated within a local database transaction run only after successful commit. Rollback discards them.

## Problem

Repositories in `core:data` schedule background writes after local changes. Composite operations such as creating a transaction and updating the balance run atomically in Room through `TransactionRunner.runInTransaction` and `rollbackOnError()`.

Previously the network request could start before commit. If a later step caused rollback:

- The server could retain a phantom transaction and update the balance via `AccountTransactionService`.
- The upload's `onSuccess` could overwrite rolled-back data and mark the balance `SYNCED`.
- The next pull could restore the phantom locally under last-write-wins.

Network calls cannot be rolled back, so they must wait for commit.

## Solution: a queue in the coroutine context

All three components live in `core:data`.

| Component | Role |
|---|---|
| [`PostCommitSyncQueue`](../core/data/src/main/java/soft/divan/financemanager/core/data/transaction/PostCommitSyncQueue.kt) | `CoroutineContext.Element` holding a thread-safe queue of deferred actions (`add` and `drain`) |
| [`AppCoroutineContext.launchSync`](../core/data/src/main/java/soft/divan/financemanager/core/data/util/coroutine/AppCoroutineContext.kt) | Enqueues actions inside a transaction and launches immediately outside it |
| [`RoomTransactionRunner`](../core/data/src/main/java/soft/divan/financemanager/core/data/transaction/impl/RoomTransactionRunner.kt) | Places the queue in the block context and dispatches it after commit only |

### Execution flow

```mermaid
sequenceDiagram
    participant UC as UseCase
    participant TR as RoomTransactionRunner
    participant Room as Room (withTransaction)
    participant Repo as Repository
    participant Q as PostCommitSyncQueue
    participant Net as SyncManager (network)

    UC->>TR: runInTransaction { block }
    TR->>TR: queue = PostCommitSyncQueue()
    TR->>Room: withContext(queue) { withTransaction { block } }
    Room->>Repo: create()/update()/delete()
    Repo->>Q: launchSync { push } → queue.add(push)
    Note over Repo,Q: enqueue without launching
    alt block succeeds
        Room-->>TR: COMMIT
        TR->>Q: drain()
        TR->>Net: launch { push } (for each action)
    else rollbackOnError() throws
        Room-->>TR: ROLLBACK
        Note over TR,Q: drain() not called — actions discarded
    end
```

### Why the queue is visible inside `db.withTransaction`

Coroutine context elements propagate down the suspend call chain. `withContext` merges contexts. When Room switches to its transaction dispatcher inside `withTransaction`, only the dispatcher changes. Repositories can still access `currentCoroutineContext()[PostCommitSyncQueue]`. [RoomTransactionRunnerTest](../core/data/src/test/java/soft/divan/financemanager/core/data/transaction/impl/RoomTransactionRunnerTest.kt) verifies this with in-memory Room.

### Two execution modes

Repositories call `launchSync` without knowing whether a transaction surrounds them.

- Outside a transaction, e.g. `MyAccountsViewModel` → `AccountRepository.create`, the context has no queue and the upload starts immediately.
- Inside `runInTransaction`, e.g. `feature:transaction` use cases, the queue defers actions until commit.

## Guarantees and limits

A network write queued via `launchSync` never starts before commit. Rollback discards all such writes. Concurrent transactions have independent queues per `runInTransaction`.

1. Repository Flow methods (`getAll()` and `getByAccountAndPeriod()`) are not suspend functions, so they cannot access the coroutine context. Their immediate `launch` triggers server reads outside transactions. Keep them outside `runInTransaction`.
2. Nested `runInTransaction` joins the outer transaction and uses its queue. Deferred work runs after the outer commit. Inner rollback aborts the entire operation. `TransactionRollbackException` propagates through the inner level so the result matches the database state. Repositories can therefore guarantee atomic writes whether or not a use case opened a transaction.
3. A crash between commit and dispatch loses immediate uploads. WorkManager processes the committed [outbox](outbox.md) on the next run. Immediate dispatch reduces latency and periodic sync provides eventual consistency.
4. A failed deferred action runs in `applicationScope` (`SupervisorJob` and `CoroutineExceptionHandler`) without crashing the app. The entry stays `PENDING_*` for background retry.
5. The queue dispatches in FIFO order. Each action runs in its own coroutine, so they can overlap. Use a single coroutine if strict sequencing becomes necessary.
6. Guest or offline uploads start after commit but `GuestAccessInterceptor` can block them. A `Failure` leaves the state `PENDING_*` until sign-in or connectivity returns.

## Rules for new code

- Use `appCoroutineContext.launchSync { … }` instead of `launch { … }` for background sync after writes in suspend repository methods.
- Route side effects that cannot be rolled back, such as networking, WorkManager and notifications, through `launchSync` inside `runInTransaction`.
- Wrap composite operations in `runInTransaction` with `rollbackOnError()`. Return `DomainResult` from the block.
- Avoid sending account balances for transaction changes. The server recalculates the balance (`AccountRepository.updateBalanceLocal`). Sending it separately would apply the amount twice.

## Tests

- [RoomTransactionRunnerTest](../core/data/src/test/java/soft/divan/financemanager/core/data/transaction/impl/RoomTransactionRunnerTest.kt) uses Robolectric and in-memory Room to verify deferred execution, commit, rollback and dispatch order.
- [DefaultAppCoroutineContextTest](../core/data/src/test/java/soft/divan/financemanager/core/data/util/coroutine/impl/DefaultAppCoroutineContextTest.kt) verifies that `launchSync` runs immediately without a queue and defers with one.
