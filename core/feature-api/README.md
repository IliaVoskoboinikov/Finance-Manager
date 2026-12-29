# `:core:feature-api`

**English** · [Русский](README.ru.md)

## Responsibility

Navigation contract between features using **Navigation 3**.

- Each feature implements `FeatureApi` (`key` and `registerEntries(...)`). The app injects implementations through Hilt and builds a shared `entryProvider`.
- `Navigator` exposes `goTo` and `back(from)`. The app implements it, hiding whether the stack is shared or per tab. Both operations are idempotent so a double tap cannot open or dismiss an extra screen.
- `NavExt` provides `EntryProviderScope<NavKey>.register(featureApi, ...)`.

Screen keys (`NavKey`) are declared in `:feature:*:api` and must be `@Serializable` for Navigation 3 to restore the back stack after process death. See [Navigation 3](../../docs/navigation3.md).

All `:feature:*:api` modules depend on this module.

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
    :core:feature-api

    classDef android-library fill:#9BF6FF,stroke:#000,stroke-width:2px,color:#000;
```
