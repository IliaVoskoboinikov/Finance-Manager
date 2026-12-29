# `:sync`

**English** · [Русский](README.ru.md)

## Responsibility

Application data synchronization.

- `SyncWorker` runs only while local data is open. If a PIN-level database is locked or the key is lost, it returns `Result.success()` without work. `retry()` would cause repeated attempts on a closed database. In a fresh process the worker waits for key initialization.
- `SyncInitializer` schedules periodic sync and a one-time run on each transition to `Open`, including every PIN unlock. See [encryption](../docs/encryption.md).
- `WorkManagerSyncScheduler` sets `EXPONENTIAL` backoff for both requests starting at `OutboxRetryPolicy.BASE_DELAY_MILLIS`. Sync requests a retry even when an outbox entry is waiting for its own backoff. The next run should respect that deadline. See [deferred entries](../docs/outbox.md#postponed-entries).

The sync foreground notification strings (channel name, description and title) live in `res/values` and `res/values-ru`.

## Module dependency graph

<!--region graph-->

```mermaid
---
config:
  layout: elk
  elk:
    nodePlacementStrategy: SIMPLE
---
graph TB
    :sync --> :core:data
    :sync --> :core:common
    :sync --> :core:workmanager
    :sync --> :core:domain

    classDef android-library fill:#9BF6FF,stroke:#000,stroke-width:2px,color:#000;
```
