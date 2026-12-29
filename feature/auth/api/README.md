# `:feature:auth:api`

**English** · [Русский](README.ru.md)

## Responsibility

Public authentication API. Screen keys include `AuthKey` for the initial sign-in screen, `ProfileKey` and `ProfileAuthKey`. `AuthFeatureApi` also registers the root sign-in screen through `registerRootEntries` with the `onAuthSuccess` callback.

## Module dependency graph

<!--region graph-->

```mermaid
graph TB
    :feature:auth:api --> :core:feature-api

    classDef android-library fill:#9BF6FF,stroke:#000,stroke-width:2px,color:#000;
```
