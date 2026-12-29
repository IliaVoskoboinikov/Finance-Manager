# `:core:workmanager`

**English** · [Русский](README.ru.md)

## Responsibility

Shared WorkManager infrastructure for libraries. It provides `DelegatingWorker`, `HiltWorkerFactoryEntryPoint` and `KClass<out CoroutineWorker>.delegatedData()`.

`:app` uses default WorkManager initialization without `Configuration.Provider`. The system factory can instantiate only workers with `(Context, WorkerParameters)` and cannot supply dependencies to `@HiltWorker`. Enqueue `DelegatingWorker` with the target worker name in `inputData`. It resolves the target through `HiltWorkerFactory`.

The module was extracted from `:sync` when `:core:notifications` also needed to schedule `@HiltWorker`. Moving the shared infrastructure into core avoids a forbidden `core:* → :sync` dependency.

`androidx.work` and `hilt-work` are `api` dependencies because they form part of the public contract.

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
    :core:workmanager

    classDef android-library fill:#9BF6FF,stroke:#000,stroke-width:2px,color:#000;
```
