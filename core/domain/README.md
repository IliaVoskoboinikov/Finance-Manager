# `:core:domain`

**English** · [Русский](README.ru.md)

## Responsibility

Business logic and domain models.

The local data contract is independent of Android and keys. It defines `LocalDataState` (open, PIN-locked or key lost), the data generation (`ObserveLocalDataGenerationUseCase`, incremented on every wipe), `DataProtectionLevel`, unlock and protection-change results and the `LocalDataAccessRepository` and `DataProtectionRepository` interfaces. See `:core:data` for implementations and [encryption](../../docs/encryption.md) for the design.

`utli/UiDateFormatter` formats `Instant` for display using the device's time zone and locale. `withDate` and `withTime` change the date or time separately. The formatter deliberately avoids parsing display strings back because they omit seconds.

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
    :core:domain

    classDef android-library fill:#9BF6FF,stroke:#000,stroke-width:2px,color:#000;
```
