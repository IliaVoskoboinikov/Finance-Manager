# Build Logic (Convention Plugins)

[English](README.md) · **Русский**

Этот модуль **build-logic** содержит набор convention-плагинов Gradle, которые инкапсулируют общую build‑конфигурацию проекта и позволяют:

- централизовать настройки Android / Kotlin / JVM
- уменьшить дублирование `build.gradle.kts`
- стандартизировать архитектуру модулей
- ускорить и упростить масштабирование проекта

Модуль реализован с использованием **Gradle Version Catalog**, **Kotlin DSL** и best‑practice подхода *Convention over Configuration*.

---

## Структура модуля

```
build-logic/
├── convention/
│   ├── AndroidBaseConventionPlugin
│   ├── AndroidAppConventionPlugin
│   ├── AndroidAppFirebaseConventionPlugin
│   ├── CoreConventionPlugin
│   ├── FeatureApiConventionPlugin
│   ├── FeatureImplConventionPlugin
│   ├── HiltConventionPlugin
│   ├── JvmLibraryConventionPlugin
│   ├── BuildTimeTrackerConventionPlugin
│   └── utils (libs, Conf, namespace, android config, navgraph)
├── settings.gradle.kts
└── build.gradle.kts
```

---

## Общие утилиты

### `Const`
Единая точка для базовых констант проекта:

- `NAMESPACE`
- `COMPILE_SDK`
- `MIN_SDK`
- `JAVA_VERSION`
- `VERSION_CODE / VERSION_NAME`

Используется всеми Android‑плагинами.

---

### `Conf`
Абстракция над Gradle конфигурациями:

- `implementation`
- `debugImplementation`
- `testImplementation`
- `api`
- `ksp`

Позволяет избежать строковых литералов в плагинах.

---

### Version Catalog helpers

Упрощённый доступ к `libs.versions.toml`:

- `Project.libs`
- `Project.lib(alias)`
- `Project.bundle(alias)`
- `Project.version(alias)`
- `Project.applyPlugin(alias)`

---

### Namespace generation

```kotlin
fun generateNamespace(project: Project): String
```

Namespace формируется автоматически на основе `project.path`:

```
:feature:auth → soft.divan.financemanager.feature.auth
```

Это избавляет от ручного задания `namespace` в каждом модуле.

---

## Android Base Configuration

### `configureBaseAndroid()`

Общая Android‑конфигурация для **application** и **library** модулей:

- `compileSdk`
- `minSdk`
- `namespace`
- `release` buildType с ProGuard
- `Java/Kotlin compatibility`

Используется всеми Android convention‑плагинами.

---

## Compose dependencies

### `addDefaultComposeDependencies()`

Подключает базовый набор Compose‑зависимостей:

- Compose BOM
- `ui-tooling-preview`
- `material3`
- `hilt-navigation-compose`

Используется в `app` и `feature:impl` модулях.

---

## Test dependencies

### `addDefaultUnitTestDependencies()`

Подключает как `testImplementation` общий набор для unit‑тестов
(бандл `unit-test` из `libs.versions.toml`):

- `junit`
- `mockk`
- `assertj-core`
- `kotlinx-coroutines-test`

Применяется автоматически в `soft-divan-jvm-library`, `soft-divan-core` и
`soft-divan-feature-impl`, поэтому модули больше не дублируют эти зависимости.
Специфичные для модуля тестовые библиотеки (например `robolectric` или
`androidTestImplementation`) по‑прежнему указываются в самом модуле.

---

## Convention плагины

### `soft-divan-android-base`
**Базовый Android плагин**

Применяет:

- `kotlin-android`
- `ktlint`
- общие Kotlin compiler options
- кастомные lint checks (`:lint`)

Используется всеми Android модулями.

---

### `soft-divan-android-app`
**Application‑модуль**

Применяет:

- android application
- compose
- kotlin-serialization (ключи корневого графа навигации)
- hilt
- firebase
- navgraph (агрегация карты навигации, `configureNavGraph()`)
- graph plugin
- build time tracker

Настраивает:

- versionCode / versionName
- targetSdk
- Compose
- стандартные Compose зависимости

---

### `soft-divan-firebase`
**Firebase для application**

Подключает:

- Firebase BOM
- Crashlytics

Плагин `AndroidAppFirebaseConventionPlugin` применяет плагины Google Services и Crashlytics
по умолчанию и при `-PofflineDemo=false`. Только точная строка `-PofflineDemo=true` отключает
оба плагина. Локальный Firebase-конфиг тогда не обрабатывается. Зависимости Firebase BOM
и Crashlytics остаются в classpath приложения, так как их API нужны общему коду.

Из корня репозитория запусти `./gradlew -p build-logic :convention:test --tests FirebaseConventionFunctionalTest`.
TestKit проверяет плагины без свойства и при значениях `false`, `true` и `TRUE`.

Конфигурация по buildType:

- `debug` → crashlytics disabled
- `release` → crashlytics enabled

---

### `soft-divan-core`
**Core / common Android library**

- `android-library`
- `soft-divan-android-base`

Подключает unit‑test бандл (`addDefaultUnitTestDependencies()`).

Без Compose и DI.

---

### `soft-divan-feature-api`
**API слой фичи**

Используется для:

- contracts
- interfaces
- public models
- ключи навигации (`NavKey`)

Применяет плагин `kotlin-serialization` и подключает `kotlinx-serialization-core`:
ключи экранов помечаются `@Serializable`, по ним Navigation 3 восстанавливает back stack.

Без Compose и реализаций.

---

### `soft-divan-feature-impl`
**Реализация фичи**

Применяет:

- android library
- compose
- hilt
- navgraph (`configureNavGraph()`)

Подключает:

- Compose dependencies
- `ui-tooling` для debug
- unit‑test бандл (`addDefaultUnitTestDependencies()`)

---

### `configureNavGraph()`
**Карта навигации**

Не отдельный плагин, а утилита (`soft/divan/financemanager/NavGraph.kt`), которую применяют
`soft-divan-feature-impl` и `soft-divan-android-app`. Подключает
`com.github.skydoves.navgraph`: KSP-процессор собирает граф экранов модуля из аннотаций
`@NavDestination` / `@NavEdge` / `@NavPreview`, `:app` агрегирует графы всех фич.

Фиксирует `renderBackend = LAYOUTLIB` (иначе плагин генерирует Robolectric-тест рендера в
`testDebugUnitTest`) и снимает `failOnNoDiscoveredTests` в модулях без `src/test` — плагин
включает `includeAndroidResources`, из-за чего пустая задача тестов перестаёт быть
`NO-SOURCE`. Подробности — [`docs/nav-graph.md`](../docs/nav-graph.ru.md).

---

### `soft-divan-hilt`
**Hilt DI**

Применяет:

- `hilt`
- `ksp`

Подключает:

- `hilt-android`
- `hilt-compiler`

---

### `soft-divan-jvm-library`
**Чистый JVM / domain модуль**

Применяет:

- `java-library`
- `kotlin-jvm`
- `ktlint`

Подключает:

- `kotlinx-coroutines-core`
- `javax.inject`
- unit‑test бандл (`addDefaultUnitTestDependencies()`)

---

### `soft-divan-build-time-tracker`
**Анализ времени сборки**

Настройки:

- CSV отчёты
- сортировка по времени
- min task duration = 1s
- отчёты в `build/reports/buildTimeTracker`

---

## Подключение в проект

`settings.gradle.kts` основного проекта:

```kotlin
includeBuild("build-logic")
```

Использование в модулях:

```kotlin
plugins {
    alias(libs.plugins.soft.divan.feature.impl)
}
```

---

## Сборка самого build-logic

- **ktlint** для кода build-logic использует ту же версию CLI, что и основной проект
  (`libs.versions.ktlintCli`). Без явной версии плагин брал свой дефолт (1.5.0).
- **Security constraints.** `kotlin-dsl` тянет KGP той версии Kotlin, что встроена в Gradle,
  поэтому buildscript поднимает её до `libs.versions.kotlin` (GHSA-r937-wjx7-w2jp). Побочный
  эффект — предупреждение `Unsupported Kotlin plugin version` при конфигурации build-logic.
  logback из ktlint-cli поднимается bundle'ом `security-constraints-ktlint`.
  Реестр и условия удаления — [`docs/dependency-vulnerabilities.md`](../docs/dependency-vulnerabilities.ru.md).
