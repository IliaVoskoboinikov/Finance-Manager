# Модуляризация и зависимости

[English](module-rules.md) · **Русский**

## Структура

- Разделяй фичи на `:api` и `:impl`.
  - `:api` содержит ключи навигации (`@Serializable` `NavKey`), интерфейс `<Name>FeatureApi` и минимальные публичные модели.
  - `:impl` содержит UI, ViewModel, модули Hilt и при необходимости локальные пакеты `domain` и `data`.
- `core:*` не зависит от `feature:*` и `app`.

## Зависимости

- `feature:*:impl` → `feature:*:api`
- `feature:*:impl` → `core:*`
- `feature:*:impl` → `feature:other:api`. Зависимость от чужого `:impl` запрещена.
- `app` → все `feature:*:api` и `feature:*:impl`.
- Любое новое ребро, даже разрешённое `feature:*:impl -> feature:other:api`, увеличивает CCD. `aalekhCheck` падает с `metric-regression`. Для намеренного изменения выполни `./gradlew aalekhBaseline aalekhSnapshot` и добавь `config/aalekh/*.json`.

## Сборка

- Используй convention plugins `soft.divan.*` из `build-logic`.
  - `soft.divan.core` для Android-модулей `core:*` и `:sync`.
  - `soft.divan.jvm.library` для Kotlin/JVM (`core:domain`, `:konsist`).
  - `soft.divan.feature.api` для API.
  - `soft.divan.feature.impl` для реализации. Он подключает Compose и `soft.divan.hilt`.
  - `soft.divan.android.app` только для `:app`.
  - `soft.divan.hilt` вместе с `soft.divan.core` при использовании Hilt.
  - Остальные (`soft.divan.android.base`, `.firebase`, `.module.graph`, `.check.conventions`, `.ruler`, `.dependency.guard`, `.build.time.tracker`) подключают сами плагины.
  - Исключение — `:lint` с `java-library`, Kotlin JVM и `com.android.lint`.
- В `README.md` (в `app` — `README.MD`) и `README.ru.md` каждого модуля опиши назначение и зависимости.

## Создание модуля

1. Определи назначение и проверь существующие модули.
2. Используй convention plugins.
3. Добавь модуль в `settings.gradle.kts`.
4. Создай `README.md` и `README.ru.md`.
5. Проверь граф командой `./gradlew :app:assertModuleGraph`.
