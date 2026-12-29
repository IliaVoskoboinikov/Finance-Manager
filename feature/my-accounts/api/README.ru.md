# `:feature:my-accounts:api`

[English](README.md) · **Русский**

## Назначение

Предоставление API для просмотра списка счетов пользователя.

## Граф зависимостей модуля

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
