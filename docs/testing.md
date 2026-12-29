# Тестирование и покрытие

Документ описывает подход к тестированию **Finance Manager**: какие уровни тестов есть,
какими инструментами они пишутся, как измеряется покрытие (Kover) и как всё это запускать.

## Цели

- Покрыть юнит-тестами тестируемую на JVM логику (домен, данные, синхронизация,
  ViewModel'и, мапперы). Гейт CI — **70 %** по строкам (ниже — красный прогон), ориентир —
  **90 %**. Ориентир не гейт: код ради покрытия не пишем и не перекраиваем, а тесты, которые
  ничего не проверяют, а только проходят строки, не добавляем. Новая логика — с тестами
  на поведение; тривиальный код без тестов допустим, пока покрытие выше гейта.
- Проверять поведение, а не реализацию: happy-path, граничные случаи, сценарии ошибок.
- Держать быстрый фидбэк: основная масса тестов — обычные JVM-юниты без эмулятора.
- Изолировать «тяжёлые» тесты (Room, WorkManager, системные API) в Robolectric, но так,
  чтобы они по-прежнему запускались в `testDebugUnitTest` (без instrumentation/эмулятора).

## Пирамида тестов

```
        ┌───────────────────────────────────────────┐
        │  Gradle TestKit (build-logic)             │  реальные Gradle-сборки конвеншенов
        ├───────────────────────────────────────────┤
        │  Robolectric (Room DAO, WorkManager,      │  Android-фреймворк на JVM,
        │  ConnectivityManager, Locale, биометрия)  │  без эмулятора
        ├───────────────────────────────────────────┤
        │  JVM unit (домен, данные, sync, VM,       │  ~90 % всех тестов,
        │  мапперы, DI-фабрики)                      │  MockK + AssertJ + coroutines-test
        └───────────────────────────────────────────┘
```

## Инструменты

| Инструмент | Зачем |
|------------|-------|
| **JUnit 4** | Базовый раннер (`@Test`, `@Before`, `@RunWith`). |
| **MockK** | Моки зависимостей; `mockkStatic`/`mockkObject` для статических мостов (Firebase, `Log`, `EntryPointAccessors`, `WorkManager`, `VibrationEffect`, `BiometricManager`). |
| **AssertJ** | Флюентные ассерты (`assertThat(...).isEqualTo(...)`, `isEqualByComparingTo` для денег). |
| **kotlinx-coroutines-test** | `runTest`, `UnconfinedTestDispatcher`, `Dispatchers.setMain/resetMain` для тестов корутин и `StateFlow`. |
| **Robolectric** | Реализация Android-фреймворка на JVM: in-memory Room, `Shadow*` для `ConnectivityManager`, `NotificationManager` и т.п. |
| **androidx.work:work-testing** | `TestListenableWorkerBuilder` для `CoroutineWorker`. |
| **Gradle TestKit** | Функциональные тесты конвеншен-плагинов из `build-logic` через реальный `GradleRunner`. |
| **Kover** | Измерение и верификация покрытия (см. ниже). |

Стандартный набор (`JUnit + MockK + AssertJ + coroutines-test`) подключается автоматически
конвеншен-плагинами `soft.divan.core`, `soft.divan.jvm.library`, `soft.divan.feature.impl`
(бандл `unit-test` в `libs.versions.toml`, см. `TestDependencies.kt`). Модуль-специфичные
зависимости (Robolectric, `work-testing`, `androidx.test:core`) объявляются в `build.gradle.kts`
конкретного модуля.

## Что такое Kover

**Kover** (JetBrains Kotlin Coverage) — Gradle-плагин для измерения покрытия Kotlin-кода
тестами. Аналог JaCoCo, но «родной» для Kotlin: корректно понимает inline-функции,
корутины, `data class`, лямбды и не считает синтетический байт-код как непокрытый.

Подключён в корневом `build.gradle.kts` через `merge { allProjects() }` — это агрегирует
покрытие по **всем** модулям в один отчёт (`createVariant("full")`, объединяющий JVM- и
Android-`debug`-варианты). Ключевые задачи:

| Задача | Что делает |
|--------|-----------|
| `./gradlew koverHtmlReportFull` | HTML-отчёт: `build/reports/kover/htmlFull/index.html`. |
| `./gradlew koverXmlReportFull` | XML-отчёт (для CI/парсинга): `build/reports/kover/reportFull.xml`. |
| `./gradlew koverVerifyFull` | Проверяет порог `minLineCoverage` (70 %) по строкам; падает, если ниже. |

Фактическое покрытие тестируемого кода — **~99.6 %** по строкам.

### Что исключено из знаменателя

Метрика считает только **тестируемую** логику. В `kover { reports { filters { excludes { … } } } }`
исключены:

- **Сгенерированный код** — Hilt/Dagger (`*_Factory`, `*_HiltModules*`, `Hilt_*`, `Dagger*`),
  Room `*_Impl`, `BuildConfig`, `ComposableSingletons*`, `androidGeneratedClasses()`.
- **UI-слой** — всё с `@Composable`/`@Preview`, `*Activity`, `App`, navigation `*FeatureImpl`.
  Compose-тестов пока нет (см. «Ограничения»), поэтому экраны не входят в метрику.

Важно: `build-logic` (конвеншен-плагины) — это **included build**, он не попадает в
Kover-метрику основного проекта. Его тесты запускаются и считаются отдельно.

## Как запускать

```bash
# Все юнит-тесты (Debug), включая Robolectric
./gradlew testDebugUnitTest

# Чистые JVM-модули (core:domain, lint) — задача называется просто `test`
./gradlew :core:domain:test :lint:test

# Тесты конвеншен-плагинов (included build)
./gradlew :build-logic:convention:test

# Покрытие
./gradlew koverHtmlReportFull      # человекочитаемый отчёт
./gradlew koverVerifyFull          # гейт 70 %

# Полный локальный гейт «как в CI»
./gradlew testDebugUnitTest :lint:test :core:domain:test \
          ktlintCheck detekt koverVerifyFull
```

## Конвенции и типовые приёмы

- **ViewModel'и.** Диспетчер инжектится (`@IoDispatcher CoroutineDispatcher`), в тестах
  передаётся `UnconfinedTestDispatcher()`. Для `Dispatchers.Main` — `Dispatchers.setMain()`
  в `@Before` и `resetMain()` в `@After`. Для «горячих» `StateFlow` с `WhileSubscribed`
  подписка стартует через отдельную корутину-коллектор, которую в конце `job.cancel()`.
- **Деньги.** Сравнивать `BigDecimal` через `isEqualByComparingTo`, а не `isEqualTo`
  (scale отличается: `100` vs `100.00`).
- **Фоновая работа репозиториев.** Репозитории пускают синхронизацию через
  `AppCoroutineContext.launch {}`. В тестах вместо реального контекста —
  `RecordingAppCoroutineContext`: он не запускает блоки сразу, а записывает их, чтобы
  сначала проверить синхронный результат, а затем детерминированно выполнить фон (`runAll()`).
- **Статические мосты.** `Log`, `FirebaseCrashlytics`, `EntryPointAccessors`, `WorkManager`,
  `VibrationEffect`, `BiometricManager` — через `mockkStatic`/`mockkObject` с `unmockk*` в `@After`.
- **Room DAO.** In-memory база (`Room.inMemoryDatabaseBuilder`), базовый класс `RoomDaoTest`
  поднимает/закрывает её. Даты в `getByAccountAndPeriod` сравниваются строками с
  `date(..., 'localtime')`, поэтому в тестах отметки времени строятся от локального полудня —
  чтобы ожидания не зависели от таймзоны машины.
- **Gradle TestKit.** `GradleRunner` с `withPluginClasspath()` собирает временный проект во
  `TemporaryFolder`, применяет `soft.divan.check.conventions` и проверяет, что нарушения
  конвенций реально валят сборку (`buildAndFail()`), а корректная структура — проходит (`build()`).

## Покрытие по слоям

Юнит-тестами (JVM + Robolectric) покрыты:

- **Домен** (`core:domain`) — модели, `DomainResult`, use-case'ы, `UiDateFormatter`, мапперы enum.
- **Данные** (`core:data`) — мапперы, `safeApiCall`/`safeDbCall` (все ветки ошибок),
  4 репозитория, источники данных, 3 sync-менеджера (pull/push, last-write-wins),
  `RoomTransactionRunner`.
- **БД** (`core:database`) — 4 DAO и открытие базы из prepackaged-ассета (Robolectric).
- **Сеть** (`core:network`) — интерцепторы, `BigDecimalTypeAdapter`, DI OkHttp/Retrofit,
  `ConnectivityManagerNetworkMonitor` (Robolectric).
- **Синхронизация** (`sync`) — репозиторий, use-case'ы, `SyncCoordinator`, планировщик
  WorkManager, `SyncWorker`/`DelegatingWorker`/уведомления (Robolectric).
- **Фичи** — все ViewModel'и (состояния, события, ошибки), use-case'ы, мапперы, DataStore-источники.
- **build-logic** — `CheckConventionsPlugin` (проверки плагинов и архитектурных зависимостей),
  `generateNamespace`, константы — ProjectBuilder + Gradle TestKit.

## CI

Покрытие проверяется в CI отдельной джобой `run-coverage` (`.github/workflows/ci.yml`), которая
вызывает composite action `./.github/actions/coverage` (по образцу `ktlint` — рендер-логика
вынесена из workflow в action). Внутри action, по порядку:

1. `:koverHtmlReportFull` + `:koverXmlReportFull` — генерируют агрегированный отчёт (до гейта,
   чтобы HTML/summary были доступны даже при провале порога; ведущий `:` — только корневая
   задача, без no-op в модулях).
2. **Coverage summary** — парсит XML и выводит таблицу LINE/BRANCH-покрытия в сводку прогона
   (`$GITHUB_STEP_SUMMARY`).
3. `:koverVerifyFull` — гейт: падает, если покрытие ниже порога `minLineCoverage` из корневого
   `build.gradle.kts` (единственный источник истины для числа).

Сама джоба после action грузит HTML-отчёт артефактом `kover-coverage-html` (`if: always()`).

## Ограничения

- **Compose UI не тестируется.** Экраны и компоненты `core:uikit` исключены из Kover-метрики,
  тестов на них пока нет.
- Инструментальные тесты SQLCipher, Android Keystore и хранилища идут на
  [эмуляторах в CI](../.github/workflows/device-tests.yml). Для проверки миграций
  запусти `./gradlew :core:database:connectedDebugAndroidTest`. В `SqlCipherDatabaseFactoryTest`
  помощник `MigrationTestHelper` сверяет каждый переход с [экспортированной схемой](bd.md).
  Отдельные тесты открывают базы версий 9, 10 и 11 через рабочую фабрику и проверяют
  [сохранность данных после обновления](../core/database/README.md#проверка-миграций).
- **Compose Preview Screenshot Testing не подключён.** Официальная настройка плагина
  `com.android.compose.screenshot` — два шага: флаг `android.experimental.enableScreenshotTest=true`
  в корневом `gradle.properties` и `experimentalProperties["android.experimental.enableScreenshotTest"] = true`
  в блоке `android {}` модуля. Без глобального флага не обойтись: плагин читает его в момент
  применения, одного `experimentalProperties` или флага в `gradle.properties` модуля мало. А с
  глобальным флагом ktlint 14.2.0 падает в `:app` с `Cannot add task
  'runKtlintCheckOverAndroidTestSourceSet' as a task with that name already exists`, более новой
  версии ktlint-плагина нет. Рабочая альтернатива — Roborazzi: Robolectric, обычный
  `test`-source set, без экспериментальных флагов AGP. Начиная с AGP 9.5.0-alpha03 Google
  рекомендует настраивать скриншот-тесты через AGP test suites вместо отдельного плагина —
  после обновления AGP этот путь стоит перепроверить.

## Связанные задачи

| Задача | О чём |
| :--- | :--- |
| [FM-111](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/111) | Compose UI-тесты: экраны, `core:uikit`, `*FeatureImpl` |
| [FM-112](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/112) | скриншот-тесты на Roborazzi |
| [FM-107](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/107) | настоящие миграции Room и `MigrationTestHelper` |
| [FM-83](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/83) | instrumented-тесты и эмулятор в CI |
| [FM-135](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/135) | добить покрытие: хвосты и фильтры Kover |

## Ключевые файлы

| Файл | Роль |
| :--- | :--- |
| [`build.gradle.kts`](../build.gradle.kts) | Kover: фильтры знаменателя и порог `minLineCoverage` |
| [`gradle/libs.versions.toml`](../gradle/libs.versions.toml) | бандл `unit-test`: JUnit, MockK, AssertJ, coroutines-test |
| [`.github/actions/coverage/action.yml`](../.github/actions/coverage/action.yml) | отчёты, сводка и гейт покрытия в CI |
| [`build-logic/convention/`](../build-logic/convention/) | конвеншен-плагины, которые подключают тестовый стек, и их TestKit-тесты |
