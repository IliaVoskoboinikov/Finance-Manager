# `:feature:category:api`

[English](README.md) · **Русский**

## Назначение

Предоставление API для работы с категориями.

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
    :feature:category:api --> :core:feature-api

    classDef android-library fill:#9BF6FF,stroke:#000,stroke-width:2px,color:#000;
```
