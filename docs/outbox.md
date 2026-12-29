# Outbox — outgoing operations

**English** · [Русский](outbox.ru.md)

How local changes reach the server, what the queue stores, how failures are handled and why retries are safe.

See [Idempotency](./idempotency.md) for duplicate prevention, [Post-commit sync](./post-commit-sync.md) for deferred scheduling and [Synchronization](./synchronization.md) for server pulls.

## Why an outbox?

Finance Manager writes to Room first and tells the server later. Each change requires two writes in separate systems without a shared transaction. This dual-write problem has two failure modes.

- If the app closes or the network fails after the database write, the change remains only on the device.
- If the server accepts the change before the local transaction rolls back, the server has a phantom record.

The server may also apply a request whose response never reaches the client. A retry can then create a duplicate.

The outbox removes network access from the write path. The app queues the operation in the same database transaction as the data. A separate process handles delivery and retries.

## How it works

```mermaid
flowchart LR
    UI["ViewModel / UseCase"] --> Repo["Repository"]

    subgraph TX["One Room transaction"]
      Domain[("Domain table<br/>transactions / account")]
      Queue[("Outbox table<br/>operation and request snapshot")]
    end

    Repo --> Domain
    Repo --> Queue

    TX -.->|"after commit"| Proc["OutboxProcessor"]
    Worker["SyncWorker<br/>(WorkManager, scheduled)"] --> Proc
    Proc --> Sender["OutboxSender<br/>Transaction / Account"]
    Sender --> Server(["Server"])
```

| Component | Role |
|---|---|
| [`OutboxEntryEntity`](../core/database/src/main/java/soft/divan/financemanager/core/database/entity/OutboxEntryEntity.kt) | Queue row with operation, request snapshot, status and attempts |
| [`OutboxEnqueuer`](../core/data/src/main/java/soft/divan/financemanager/core/data/outbox/OutboxEnqueuer.kt) | Enqueue inside the domain write transaction |
| [`OutboxProcessor`](../core/data/src/main/java/soft/divan/financemanager/core/data/outbox/OutboxProcessor.kt) | Select entries, order them and decide when to stop |
| [`OutboxEntryHandler`](../core/data/src/main/java/soft/divan/financemanager/core/data/outbox/OutboxEntryHandler.kt) | Confirm, retry or move one entry to dead letter |
| [`OutboxSender`](../core/data/src/main/java/soft/divan/financemanager/core/data/outbox/OutboxSender.kt) | Parse snapshots, call endpoints and apply the response locally |
| [`OutboxDao`](../core/database/src/main/java/soft/divan/financemanager/core/database/dao/OutboxDao.kt) | Select ready entries and update statuses |

### What an entry contains

The queue stores a request snapshot (`payload`, ready JSON). Later edits cannot change the contents of an earlier operation. `targetServerId` records the resource address for `PUT` and `DELETE` so delivery can proceed after the local row disappears.

| Field | Identifies | Example |
|---|---|---|
| `entityLocalId` | Entity being changed | Transaction `localId` |
| `dependencyKey` | Predecessor that must go first | Account `localId` |
| `formerDependencyKey` | Previous owner | Previous account `localId` on transfer, usually `null` |
| `idempotencyKey` | Operation | New UUID per enqueue |

### Enqueueing

The repository writes both records in one transaction.

```kotlin
transactionRunner.runInTransaction {
    safeDbCall(errorLogger) {
        localDataSource.insert(transactionEntity)      // Data
        outboxEnqueuer.enqueue(                        // Intent to send
            entityType = OutboxEntityType.TRANSACTION,
            entityLocalId = transactionEntity.localId,
            operation = OutboxOperation.CREATE,
            body = transactionEntity.toDto(...)
        )
    }.rollbackOnError()
    DomainResult.Success(Unit)
}
```

Rollback removes both records, preventing phantom writes. `rollbackOnError()` is essential. `safeDbCall` returns `Failure` for exceptions and Room rolls back only on an exception. Otherwise a failed `enqueue` due to a full disk or serialization error could commit a local change without a queued operation. The exception reaches the outer use case runner and rolls back the entire operation.

`enqueue` also schedules processing through `launchSync` after commit. See [post-commit sync](./post-commit-sync.md).

### Acknowledgement in one transaction

Successful delivery updates the domain row (`serverId` and pending status) and closes the outbox entry. A crash between separate writes could leave a confirmed row with an open operation. After lease expiry, idempotency would prevent duplicate effects but the extra round trip and inconsistent states would remain.

Holding a transaction across the network call would block the database until timeout. Responsibilities are split:

| Component | Role |
|---|---|
| `OutboxSender` | Calls the server and describes the local write via [OutboxLocalEffect](../core/data/src/main/java/soft/divan/financemanager/core/data/outbox/OutboxLocalEffect.kt) |
| `OutboxEntryHandler` | Applies the effect and closes the queue entry in one transaction |

```kotlin
// OutboxEntryHandler.handle: Network work finished, both writes are atomic
transactionRunner.runInTransaction {
    result.localEffect?.apply()
    localDataSource.markCompleted(entry.sequenceNo, clock.millis())
}
```

The effect reads current state inside the transaction. Set `SYNCED` only when acknowledging the last operation for the row (`OutboxDao.hasOpenOperations`). If another edit or deletion is queued, set only `serverId` and retain the pending status. Otherwise a pull could undo the edit or return a `PENDING_DELETE` row to the lists.

When creation succeeds without a response body, use the client ID for `serverId` because the server uses that ID. A `SYNCED` row without `serverId` would send later edits to dead letter.

### Addressing unconfirmed records

Before creation is acknowledged, `serverId` is `null`. The server knows the client `localId` sent in `POST`, so edits and deletes can use it immediately.

```kotlin
private fun TransactionEntity.syncId(): String = serverId ?: localId
```

The queue sends creation before edits. Without this rule, a second `CREATE` could be discarded as a duplicate and lose the edit.

The transaction's `accountId` uses the account `serverId` or falls back to its `localId`. Read it when enqueueing through `TransactionRepositoryImpl.getAccountSyncIdOrFail`. A missing account gives `NoData`. Copying `serverId` into the transaction at creation would leave stale `null` for guest and offline accounts even after confirmation (audit C4, FM-139). Guest operations wait in the queue (`Blocked`) and follow account creation after sign-in.

### End-to-end example

```mermaid
sequenceDiagram
    participant UC as UseCase
    participant TR as RoomTransactionRunner
    participant Room as Room (domain + outbox)
    participant OP as OutboxProcessor
    participant Srv as Server

    UC->>TR: runInTransaction { ... }
    TR->>Room: withTransaction { domain write + INSERT outbox(PENDING) }
    Note over Room: atomic — both writes or neither
    Room-->>TR: COMMIT
    TR->>OP: process queue (after commit)
    loop while entries are ready
        OP->>Srv: POST/PUT/DELETE + operation Idempotency-Key
        alt 2xx / retry recognized / 404 on deletion
            Srv-->>OP: success
            OP->>Room: outbox → COMPLETED, domain → SYNCED
        else 5xx / network failure
            Srv-->>OP: transient failure
            OP->>Room: attemptCount++, nextAttemptAt = backoff
        else rejected or attempts exhausted
            Srv-->>OP: terminal
            OP->>Room: outbox → FAILED (dead-letter)
        end
    end
```

## Entry lifecycle

```mermaid
stateDiagram-v2
    [*] --> PENDING: enqueue
    PENDING --> IN_PROGRESS: claimed for 5 minutes
    IN_PROGRESS --> COMPLETED: server accepted
    IN_PROGRESS --> PENDING: transient failure (attempt++, backoff)
    IN_PROGRESS --> PENDING: lease expired after process death
    IN_PROGRESS --> FAILED: rejected or attempts exhausted
    FAILED --> PENDING: manual retry
    COMPLETED --> [*]: removed after run
```

### Leases instead of permanent claims

`IN_PROGRESS` is a five-minute lease. If Android kills the process during a network call or WorkManager times out, a permanent claim would leave an invisible entry excluded from queries, counters and logs.

Queries include `PENDING` and expired `IN_PROGRESS` entries. A claim can take over only an abandoned entry, protecting active sends. Expiry consumes no attempt because background termination is routine.

### Response classification

HTTP codes distinguish temporary server failure from rejected data.

| Response | Outcome | Action |
|---|---|---|
| `2xx` | `Success` | Complete |
| `404` on delete | `Success` | Resource already absent |
| `401` | `Blocked` | Return to queue without consuming an attempt |
| `5xx` or network failure | `Transient` | Retry with backoff |
| Other `4xx` | `Terminal` | Move to dead letter |

For failed `CREATE`, read back via `GET` using the client ID. The server may have applied the operation before the response was lost. Finding the record confirms success.

### Ordering by dependency graph

Operations have three kinds of pairwise dependencies.

| Edge | Example | Reason |
|---|---|---|
| Earlier operation on the same row | Create → edit → delete | Editing a nonexistent ID returns `404` |
| Predecessor operation | Account → transaction | Unknown `accountId` is rejected |
| Dependent operation | Transactions → account deletion | Sending to a deleted account returns `400` |

The third edge reverses the second. Local account deletion does not cascade to transactions, so the queue can contain account creation, transaction creation and account deletion. Two transactions on the same account wait for the account independently.

`dependencyKey` is the account's own `localId` for account operations and the parent account's `localId` for transactions. It points to a predecessor. Treating it as a group identifier would serialize all 50 transactions of one account and allow only one per pass.

Two mechanisms enforce order.

1. `getReadyToSend` uses `NOT EXISTS` to exclude entries with open predecessors. `ORDER BY sequenceNo` alone allowed later operations to overtake entries in backoff or under lease. Only smaller `sequenceNo` values can block a row, so no cycle can form.
2. On transient failure, the processor remembers the operation and skips dependents for the rest of the pass. The selection barrier cannot see failures that occur after the query.

The same-row rule spans groups so ordering survives a change of owner.

**Changing ownership.** A transfer from account A to B has `dependencyKey = B` and `formerDependencyKey = A`. It must follow creation of B. Until delivery the server keeps the transaction on A while the local balance of A already reflects its removal.

- The third edge checks `formerDependencyKey` so deletion of A waits for the transfer.
- `hasOpenOperationsAffecting(A)` prevents `refreshFromServer` from replacing the local balance before `PUT` arrives.
- A stalled transfer also holds back operations on A.

Dead-letter cascading excludes `formerDependencyKey`. Failure to create A does not prevent an existing transaction on C from reaching B through C → A → B. If the transaction originated on A, its `PUT` will receive `404` and enter `FAILED`. Manual retry can restore it alongside other entries.

A terminally rejected transfer no longer protects A. The server still has the transaction on A and the next `refreshFromServer` can restore its amount there while the local copy remains on B. This is the general rule that `FAILED` does not block the queue, now affecting two accounts.

**Exceptions and stopping rules**

- A terminal failure moves the entry to `FAILED`. Failed creation also moves its dependents to dead letter through the same-row and predecessor edges, in one SQL statement. The cascade excludes `IN_PROGRESS` because a parallel worker owns those entries and its `scheduleRetry` could undo cancellation.
- Rejected edits or deletes do not cascade because the server resource still exists. Otherwise a name conflict (`409`) could repeatedly cancel all transactions on an account whenever the edit is retried.
- A blocked network due to guest mode or missing session stops the entire run. WorkManager retries cannot change the client state. Delivery resumes after sign-in.

#### What this fixes

| Scenario | Before | Now |
|---|---|---|
| Create in backoff followed by edit | `PUT` returned `404` and lost the edit | Edit waits |
| Leased create followed by delete | `DELETE` returned `404`, removed the local row and left a phantom on the server | Delete waits |
| One failure and two independent entries | Entire run stopped | Independent entries proceed |
| 30 transactions on one account | One per pass | One batch after the account |
| Account deletion with unsent transactions | Delete overtook them, causing `400` and dead letters | Delete waits |

### Retries and dead letters

`OutboxRetryPolicy` uses exponential backoff with equal jitter to avoid synchronized retries. After `MAX_ATTEMPTS` failures the entry becomes `FAILED`.

Unlimited retries would drain the battery and hide failures. `ErrorLogger` records failures without amounts. `OutboxRepository.observeFailedCount()` exposes the count and `retryFailed()` restores entries.

`OutboxEntryHandler` treats processing exceptions such as unreadable snapshots after DTO changes or failed local writes as transient. Each consumes an attempt. Otherwise the entry could stay `IN_PROGRESS`, return first after lease expiry and block the queue indefinitely. Report only exception types because messages may include amounts.

## Reading from the server with pending operations

A pull can arrive while a local operation is unsent. The server version cannot include that change.

```kotlin
private fun TransactionEntity.canBeOverwritten(serverUpdatedAt: String): Boolean =
    syncStatus == SyncStatus.SYNCED && TimeMapper.isAfter(serverUpdatedAt, updatedAt)
```

Last-write-wins requires the row to be `SYNCED`. The repository sets `PENDING_*` when enqueueing and the sender restores `SYNCED` only after the last operation. This keeps queue and row status synchronized.

`getById` refreshes a single record in the background. It checks `OutboxDao.hasOpenOperationsAffecting` before the request and again inside the response transaction. A transaction can change a local balance while its account stays `SYNCED`. The account check therefore includes operations citing it as a predecessor.

The second check also compares the entire row to the pre-request snapshot. A pull, user edit or transaction could change the row during the request. Balances can change without `syncStatus` or `updatedAt` changing, and an operation may finish before a stale response arrives. Comparing `updatedAt` alone is unsafe because `PUT` leaves a client timestamp and the response carries a server timestamp.

The outbox would still send its snapshot, but the UI could temporarily revert an edit or expose a `PENDING_DELETE` row as `SYNCED`. Waiting preserves local changes until delivery. A later pull can then resolve the conflict.

## What triggers processing

1. After each write `OutboxEnqueuer` schedules a run after commit.
2. `SyncWorker` → `SyncCoordinator` → `process()` runs after pull on schedule, even if pull failed.
3. `retryFailed()` restores dead letters and starts processing immediately.

### Multiple passes per run

Selection occurs once per pass. Successful delivery can unblock dependents that were absent from the batch. Repeat while the previous pass completed entries so an immediate edit need not wait for periodic sync.

- Never reconsider an entry already handled in this run.
- `MAX_PASSES × BATCH_LIMIT` caps a run at 500 entries.

Reaching the limit while making progress returns `false`. `SyncWorker` returns `Result.retry()` and WorkManager handles the remaining queue with backoff. This avoids limiting large offline or guest merges to 500 entries per startup or periodic sync. An empty retry costs less than an extra query for remaining entries.

### Postponed entries

Selection excludes future `nextAttemptAt` and active leases. Previously empty results returned `true`. When `REPLACE` interrupted a retry chain, this could defer work until periodic sync, normally four hours later.

When no other retry is needed, `OutboxDao.hasDeferredEntries` checks for:

- `PENDING` in backoff.
- Any `IN_PROGRESS`. In-process runs (`OutboxEnqueuer` and `retryFailed`) do not schedule retries. A killed process cannot report completion. The tradeoff is a few brief retries during active work.

The check uses the last selection time. Otherwise an entry becoming ready mid-send could be missed. Blocked guest or expired-session entries have `nextAttemptAt = 0` and consume no attempt. Skip this check when the network is blocked.

WorkManager schedules retries because workers cannot choose their own delay. Sync requests set `setBackoffCriteria(EXPONENTIAL, OutboxRetryPolicy.BASE_DELAY_MILLIS)` explicitly. Tests verify alignment with the default. The nth WorkManager retry waits `30 s · 2^(n−1)`. After k failures an entry waits at most `30 s · 2^(k−1)` because equal jitter shortens the delay. A chain started by the failure therefore waits until the entry is ready. Older entries can cause up to k−1 unnecessary full pulls when a periodic task has its own counter, `REPLACE` starts a new chain on unlock or the failure occurred in-process.

## Limits and guarantees

- Operations absent from local storage cannot be sent.
- Queued work survives app closure and process death during sending.
- Delivery is at least once. [Idempotency](./idempotency.md) ensures one effect.

Operations are not coalesced. Creation, two edits and deletion produce four requests. Personal finance volumes are small and coalescing conflicts with immutable snapshots. Categories are read-only and never enter the queue. `DatabaseCleanupManager` clears the queue at logout so one user's operations cannot run in another session.

## Key files

| File | Role |
|---|---|
| `core/database/.../entity/OutboxEntryEntity.kt` | Queue row |
| `core/database/.../model/OutboxStatus.kt` | Lifecycle |
| `core/database/.../dao/OutboxDao.kt` | Readiness, backoff, leases and transitions |
| `core/data/.../outbox/OutboxEnqueuer.kt` | Enqueue and schedule |
| `core/data/.../outbox/OutboxProcessor.kt` | Order, claims and passes |
| `core/data/.../outbox/OutboxEntryHandler.kt` | Retries, dead letters and atomic acknowledgement |
| `core/data/.../outbox/impl/TransactionOutboxSender.kt`, `AccountOutboxSender.kt` | Send and describe local writes |
| `core/data/.../outbox/impl/OutboxConfirmation.kt` | Status and serverId after confirmation |
| `core/data/.../outbox/OutboxLocalEffect.kt` | Local effect applied in a transaction |
| `core/data/.../outbox/OutboxCallOutcome.kt` | HTTP classification |
| `core/data/.../outbox/OutboxRetryPolicy.kt` | Backoff and attempt limit |
| `core/data/.../repository/OutboxRepositoryImpl.kt` | Failure count and manual retry |
| `sync/.../worker/SyncCoordinatorImpl.kt` | Process after pull |
