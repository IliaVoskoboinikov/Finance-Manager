# Synchronization

**English** · [Русский](synchronization.ru.md)

How Finance Manager schedules background work and synchronizes entities across modules.

> Network writes started inside a database transaction wait for a successful commit. See [Post-commit sync](./post-commit-sync.md).

## Goals

- Synchronize categories first, then accounts and finally transactions, which depend on both.
- Run work in the background through WorkManager without blocking the UI.
- Manage the periodic interval, one-time sync trigger and last successful sync time centrally.

## High-level overview

`:sync` coordinates the following modules.

- `core:data` — synchronization managers for domain entities.
- `core:network` — network requests.
- `core:database` — Room writes.
- `synchronization:api/impl` — UI for synchronization settings.

```mermaid
flowchart TB
    subgraph UI["feature:synchronization:impl"]
      SyncScreen["SynchronizationScreen\n(SynchronizationViewModel)"]
    end

    subgraph SYNC_DOMAIN[":sync – domain"]
      ObserveInterval["ObserveSyncIntervalHoursUseCase"]
      SetInterval["SetSyncIntervalHoursUseCase"]
      ObserveLastTime["ObserveLastSyncTimeUseCase"]
      SetLastTime["SetLastSyncTimeUseCase"]
    end

    subgraph SCHEDULER[":sync – scheduler"]
      Scheduler["WorkManagerSyncScheduler"]
    end

    subgraph WORKER[":sync – worker"]
      SyncWorker["SyncWorker\n(CoroutineWorker + Synchronizer)"]
    end

    subgraph DATA["core:data – pull from server"]
      CatSync["CategorySyncManagerImpl"]
      AccSync["AccountSyncManagerImpl"]
      TxSync["TransactionSyncManagerImpl"]
    end

    subgraph OUTBOX["core:data – send to server"]
      Proc["OutboxProcessor"]
    end

    SyncScreen -->|"setInterval / syncNow"| SYNC_DOMAIN
    SYNC_DOMAIN --> Scheduler
    Scheduler -->|"OneTime / PeriodicWork"| SyncWorker
    SyncWorker --> CatSync
    SyncWorker --> AccSync
    SyncWorker --> TxSync
    SyncWorker --> Proc
    SyncWorker --> SetLastTime
```

### Steps in `SyncWorker`

1. WorkManager starts `SyncWorker` on schedule or on demand through `DelegatingWorker` in `:core:workmanager`. This is shared with `:core:notifications`. See [notifications](./notifications.md).
2. `doWork()` calls `SyncCoordinator.syncAll()` to pull server data. Each step uses existing local data and can make progress even if an earlier step failed.
   - `CategorySyncManagerImpl.sync()` — categories have no dependencies.
   - `AccountSyncManagerImpl.sync()` — accounts depend on categories.
   - `TransactionSyncManagerImpl.sync()` — transactions depend on accounts.
3. `OutboxProcessor.process()` always processes outgoing operations, even after a failed pull. See [outbox](./outbox.md).
4. `runStep(name) { ... }` logs start and completion. Exceptions indicate failure. Cancellation propagates so a stopped worker cannot continue. On failure `SyncWorker` returns `Result.retry()`. An empty selection does not imply completion if an entry is waiting for backoff or another worker. WorkManager uses the same base delay as `OutboxRetryPolicy`. See [postponed entries](./outbox.md#postponed-entries).
5. After all steps succeed, `SetLastSyncTimeUseCase` records the current time.

> `syncWith` only pulls. The outbox delivers changes with retries, backoff and dead letters.

**Success criteria.** `safeApiCall` handles exceptions, so `syncWith` reports the actual pull result. Otherwise offline work would look successful, update the timestamp and skip retries. Network or server errors and failed local reads count as failures. A failed local read stops the pull to avoid inserting every server row as new. Guest mode and missing sessions block network access but retry cannot change that, so they do not count as failures. `process()` returns `false` only when entries remain unsent for a temporary reason.

**Concurrent pulls.** Merging reads local records and inserts missing ones. Two merges reading before either inserts could duplicate one server record under different `localId` values. Categories use server IDs and replace matching rows. Accounts pull as a whole, so `AccountSyncManagerImpl` skips a second pull while the first runs (`isPulling` and `Mutex`).

Transactions pull by account and period. Screens (`getByAccountAndPeriod`), `SyncWorker` and `flatMapLatest` on account, category or currency emissions can request them concurrently. Skipping a call could lose its period. `TransactionSyncManagerImpl` uses a single `Mutex` across accounts only during merging. Network requests remain parallel. A transaction moved on another device can appear in both accounts' pulls. The client recognizes its own unconfirmed record by `localId`. See [unconfirmed records](./outbox.md#addressing-unconfirmed-records).

Simplified pseudocode:

```kotlin
suspend fun syncAll(): Boolean {
    // Store results separately because `&&` would skip later steps on failure
    val categoriesPulled = runStep("CategorySync") { categorySyncManager.sync() }
    val accountsPulled = runStep("AccountSync") { accountSyncManager.sync() }
    val transactionsPulled = runStep("TransactionSync") { transactionSyncManager.sync() }
    val pulled = categoriesPulled && accountsPulled && transactionsPulled

    // Process the queue regardless of pull outcome
    val pushed = runStep("OutboxSync") { outboxProcessor.process() }

    val success = pulled && pushed
    if (success) setLastSyncTimeUseCase(System.currentTimeMillis())
    return success
}
```

### Scheduling sync with `WorkManagerSyncScheduler`

`WorkManagerSyncScheduler` manages intervals and triggers.

**Periodic sync**

```kotlin
val request = PeriodicWorkRequestBuilder<DelegatingWorker>(
    hours.toLong(),
    TimeUnit.HOURS
)
    .setConstraints(SyncConstraints)
    .setInputData(SyncWorker::class.delegatedData())
    .build()

WorkManager.getInstance(context)
    .enqueueUniquePeriodicWork(
        SYNC_PERIODIC_WORK,
        ExistingPeriodicWorkPolicy.UPDATE,
        request
    )
```

`schedulePeriodicSync` runs at startup (`SyncInitializer`) and when the interval changes (`SetSyncIntervalHoursUseCase`). `UPDATE` changes the period in place and preserves the previous run time. Startup does not reset the countdown or interrupt running work. `KEEP` retained the old period. `REPLACE` would reset the countdown at every launch.

**One-time sync**, for example when selecting **Sync now**:

```kotlin
val request = OneTimeWorkRequestBuilder<DelegatingWorker>()
    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
    .setConstraints(SyncConstraints)
    .setInputData(SyncWorker::class.delegatedData())
    .build()

WorkManager.getInstance(context)
    .enqueueUniqueWork(
        SYNC_ONE_TIME_WORK,
        ExistingWorkPolicy.REPLACE,
        request
    )
```

### Constraints and foreground execution

- `SyncConstraints` defines requirements such as connectivity and charging. See `SyncConstraints.kt`.
- `SyncWorker.getForegroundInfo()` uses `syncForegroundInfo()` for a foreground notification during sync, especially for long jobs.

## Sync domain and UI

`:sync` defines the following use cases and repository.

- `ObserveLastSyncTimeUseCase` and `ObserveSyncIntervalHoursUseCase`.
- `SetLastSyncTimeUseCase` and `SetSyncIntervalHoursUseCase`.
- `SyncRepository` and `SyncRepositoryImpl` provide access to sync data, including the DataStore interval and last sync time.

`feature:synchronization:impl` observes these use cases and builds `SynchronizationUiState`. Users can change the interval, start sync manually and see the last successful time and errors.

## Summary

`:sync` isolates synchronization. `SyncWorker` enforces categories → accounts → transactions. WorkManager handles scheduling and retries. `feature:synchronization:*` uses the domain contracts independently of networking and Room.
