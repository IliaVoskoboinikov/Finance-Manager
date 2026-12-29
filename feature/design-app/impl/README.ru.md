# `:feature:design-app:impl`

[English](README.md) · **Русский**

## Назначение

Реализация визуальных компонентов и UI-дизайна приложения.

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
    subgraph :feature
        subgraph :feature:design-app
            :feature:design-app:api
            :feature:design-app:impl
        end

        :feature:haptics:api
    end

    subgraph :core
        :core:common
        :core:uikit
        :core:feature-api
    end

    :feature:design-app:impl --> :feature:design-app:api
    :feature:design-app:impl --> :core:common
    :feature:design-app:impl --> :core:uikit
    :feature:design-app:impl --> :feature:haptics:api
    :feature:design-app:api --> :core:feature-api

    classDef android-library fill:#9BF6FF,stroke:#000,stroke-width:2px,color:#000;
```
