# `:feature:my-accounts:api`

**English** · [Русский](README.ru.md)

## Responsibility

Public API for listing user accounts.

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
    :feature:my-accounts:api --> :core:feature-api

    classDef android-library fill:#9BF6FF,stroke:#000,stroke-width:2px,color:#000;
```
