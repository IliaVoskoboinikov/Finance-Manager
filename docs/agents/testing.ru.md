# Требования к тестированию

[English](testing.md) · **Русский**

## Инструменты

- JUnit 4 — стандарт для unit-тестов.
- MockK — имитация зависимостей.
- AssertJ — цепочки проверок.
- `kotlinx-coroutines-test` — `runTest`, `UnconfinedTestDispatcher`, `Dispatchers.setMain` и `resetMain`. В каталоге версий нет Turbine. Для `StateFlow` с `WhileSubscribed` запусти отдельную корутину (`launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }`), в конце отмени её.
- Robolectric — Android на JVM (Room DAO в памяти, WorkManager, `ConnectivityManager`). Запускается в `testDebugUnitTest` без эмулятора.
- `androidx.work:work-testing` — `TestListenableWorkerBuilder` для `CoroutineWorker`.
- Gradle TestKit — функциональные тесты плагинов `build-logic` через `GradleRunner`.
- JUnit, MockK, AssertJ и coroutines-test входят в набор `unit-test`, подключаемый плагинами. Robolectric, `work-testing` и `androidx.test:core` объявляются на уровне модуля. См. `docs/testing.md`.

## Покрытие

- UseCase — проверяй поведение каждой ветви логики. Простое делегирование тестов не требует.
- ViewModel — проверяй переходы состояний и обработку событий.
- Репозитории — проверяй преобразование данных и обработку ошибок.
- Порог CI — суммарное покрытие строк тестируемого кода ≥ 70% (`./gradlew :koverVerifyFull`, правило и исключения в корневом `build.gradle.kts`). Исключены UI (`@Composable`, `@Preview`, `*ScreenKt`, Activity, `*FeatureImpl`) и сгенерированный код.
- Цель — 90%. Это ориентир. Не меняй продуктовый код ради покрытия и не пиши тесты без проверок поведения. Новую логику покрывай тестами. Простой код может оставаться без тестов при покрытии выше порога. При высоком общем покрытии Kover не заметит новую логику без тестов. Это проверяют при саморевью и в CodeRabbit.
- Порог задаётся в `minLineCoverage` в корневом `build.gradle.kts`, цель — в документации. Обновляй все упоминания одновременно. `git grep -nE "<old> ?%"` найдёт `README.md`, `README.ru.md`, `CONTRIBUTING.md`, `docs/testing.md`, `docs/agents/*.md` и KDoc над `kover {}`.

## Сценарии

- Успешное выполнение.
- Границы — пустые списки, null, максимальные и минимальные значения.
- Ошибки — таймауты, 401 Unauthorized, ограничения БД.

## Исправления

- До исправления напиши тест, воспроизведи сбой по указанной в карточке причине. Исправь код до успешного прохождения. Не ослабляй проверки.
- Сохрани тест для защиты от регрессии. Назови его по поведению, например `passes are capped so an endless supply cannot loop forever` вместо `FM-278`.
- Если баг невозможно воспроизвести на JVM даже с Robolectric (Compose UI или API устройства), не создавай фиктивный тест. Укажи это и опиши проверку на эмуляторе.

## Проверка

- Запусти `./gradlew testDebugUnitTest` перед завершением. Для JVM-модулей `:core:domain`, `:konsist` и `:lint` используй `test`. CI выполняет `./gradlew test`.
- CI использует Temurin 21. Oracle JDK проверяет JAR провайдера JCE, поэтому тесты `Cipher` в `core:security` и `core:data` могут падать локально с `ExceptionInInitializerError` в `JarVerifier`. Для воспроизведения CI запусти `./gradlew -Dorg.gradle.java.home=<Temurin 21 home> …`. Gradle хранит JDK в `~/.gradle/jdks/`.
- Не отмечай задачу завершённой при падении тестов.
