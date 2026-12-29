# Testing and coverage

**English** · [Русский](testing.ru.md)

Test levels, tools, Kover coverage and commands for Finance Manager.

## Goals

- Unit-test JVM logic in domain, data, sync, ViewModels and mappers. The CI gate is **70%** line coverage and the target is **90%**. Avoid changing code or adding tests solely for coverage. Test new behavior. Trivial code can remain untested above the gate.
- Check normal behavior, edge cases and failures.
- Keep feedback fast with JVM tests without an emulator.
- Run Room, WorkManager and system API tests with Robolectric in `testDebugUnitTest`.

## Test pyramid

```
Gradle TestKit (build-logic)        Real builds for convention plugins
Robolectric (Room DAO, WorkManager, Android on the JVM without an emulator
ConnectivityManager, locale, biometrics)
JVM unit tests (domain, data, sync, About 90% of tests
ViewModels, mappers, DI factories)  MockK + AssertJ + coroutines-test
```

## Tools

| Tool | Purpose |
|---|---|
| JUnit 4 | Runner (`@Test`, `@Before`, `@RunWith`) |
| MockK | Mock dependencies and static bridges via `mockkStatic` and `mockkObject` (Firebase, `Log`, `EntryPointAccessors`, `WorkManager`, `VibrationEffect`, `BiometricManager`) |
| AssertJ | Fluent assertions (`assertThat(...).isEqualTo(...)` and `isEqualByComparingTo` for money) |
| kotlinx-coroutines-test | `runTest`, `UnconfinedTestDispatcher`, `Dispatchers.setMain/resetMain` for coroutines and `StateFlow` |
| Robolectric | Android on JVM, in-memory Room and `Shadow*` for `ConnectivityManager` and `NotificationManager` |
| androidx.work:work-testing | `TestListenableWorkerBuilder` for `CoroutineWorker` |
| Gradle TestKit | Functional tests for `build-logic` plugins with `GradleRunner` |
| Kover | Measure and verify coverage |

`soft.divan.core`, `soft.divan.jvm.library` and `soft.divan.feature.impl` add the `unit-test` bundle from `libs.versions.toml` (see `TestDependencies.kt`). Declare Robolectric, `work-testing` and `androidx.test:core` in the module's `build.gradle.kts`.

## Kover

JetBrains Kotlin Coverage measures Kotlin test coverage. It handles inline functions, coroutines, data classes and lambdas, excluding synthetic bytecode. The root `build.gradle.kts` merges all projects via `merge { allProjects() }`. `createVariant("full")` combines JVM and Android debug variants.

| Task | Result |
|---|---|
| `./gradlew koverHtmlReportFull` | `build/reports/kover/htmlFull/index.html` |
| `./gradlew koverXmlReportFull` | `build/reports/kover/reportFull.xml` for CI |
| `./gradlew koverVerifyFull` | Enforce `minLineCoverage` at 70% |

The documented line coverage of testable code is approximately **99.6%**.

### Coverage exclusions

`kover { reports { filters { excludes { … } } } }` excludes:

- Generated Hilt/Dagger (`*_Factory`, `*_HiltModules*`, `Hilt_*`, `Dagger*`), Room `*_Impl`, `BuildConfig`, `ComposableSingletons*` and `androidGeneratedClasses()`.
- UI code with `@Composable` or `@Preview`, `*Activity`, `App` and navigation `*FeatureImpl`. Compose tests are pending.

The included `build-logic` build runs its tests separately outside the main Kover metric.

## Running tests

```bash
# All debug unit tests including Robolectric
./gradlew testDebugUnitTest

# Pure JVM modules use the `test` task
./gradlew :core:domain:test :lint:test

# Convention plugin tests (included build)
./gradlew :build-logic:convention:test

# Coverage
./gradlew koverHtmlReportFull      # HTML report
./gradlew koverVerifyFull          # 70% gate

# Local CI checks
./gradlew testDebugUnitTest :lint:test :core:domain:test \
          ktlintCheck detekt koverVerifyFull
```

## Conventions and patterns

- **ViewModels.** Inject `@IoDispatcher CoroutineDispatcher` and pass `UnconfinedTestDispatcher()` in tests. Use `Dispatchers.setMain()` in `@Before` and `resetMain()` in `@After`. Start `StateFlow` with `WhileSubscribed` via a separate collecting coroutine, then call `job.cancel()`.
- **Money.** Compare `BigDecimal` via `isEqualByComparingTo` because `isEqualTo` also compares scale (`100` vs `100.00`).
- **Background work.** For `AppCoroutineContext.launch {}` use `RecordingAppCoroutineContext`. It records actions so tests can check the immediate result before executing background work deterministically with `runAll()`.
- **Static bridges.** Use `mockkStatic` and `mockkObject` for `Log`, `FirebaseCrashlytics`, `EntryPointAccessors`, `WorkManager`, `VibrationEffect` and `BiometricManager`. Call `unmockk*` in `@After`.
- **Room DAO.** `RoomDaoTest` creates and closes an in-memory database using `Room.inMemoryDatabaseBuilder`. `getByAccountAndPeriod` compares dates as strings via `date(..., 'localtime')`. Use local noon to avoid time zone dependencies.
- **Gradle TestKit.** `GradleRunner` with `withPluginClasspath()` builds a project in `TemporaryFolder`. Apply `soft.divan.check.conventions` and verify violations with `buildAndFail()` and valid layouts with `build()`.

## Coverage by layer

- `core:domain` — models, `DomainResult`, use cases, `UiDateFormatter` and enum mappers.
- `core:data` — mappers, all `safeApiCall` and `safeDbCall` error paths, four repositories, sources, three sync managers and `RoomTransactionRunner`.
- `core:database` — four DAOs and opening a prepackaged asset (Robolectric).
- `core:network` — interceptors, `BigDecimalTypeAdapter`, OkHttp/Retrofit DI and `ConnectivityManagerNetworkMonitor` (Robolectric).
- `sync` — repository, use cases, `SyncCoordinator`, WorkManager scheduling, `SyncWorker`, `DelegatingWorker` and notifications.
- Features — ViewModel states, events and failures, use cases, mappers and DataStore sources.
- `build-logic` — `CheckConventionsPlugin`, `generateNamespace` and constants via ProjectBuilder and TestKit.

## CI

The `run-coverage` job in `.github/workflows/ci.yml` invokes `./.github/actions/coverage`. Like ktlint, it delegates reporting to the composite action.

1. `:koverHtmlReportFull` and `:koverXmlReportFull` generate aggregate reports before verification so results remain available on failure. The leading colon selects the root task.
2. Coverage summary parses XML and writes LINE and BRANCH metrics to `$GITHUB_STEP_SUMMARY`.
3. `:koverVerifyFull` fails below `minLineCoverage` in root `build.gradle.kts`.

The job uploads `kover-coverage-html` with `if: always()`.

## Limitations

- Compose screens and `core:uikit` components lack tests and are excluded from Kover.
- SQLCipher, Android Keystore and storage instrumentation tests run on [CI emulators](../.github/workflows/device-tests.yml). Run `./gradlew :core:database:connectedDebugAndroidTest` for migration testing with MigrationTestHelper and an encrypted [schema 9](bd.md) file.
- Compose Preview Screenshot Testing is disabled. The `com.android.compose.screenshot` plugin needs `android.experimental.enableScreenshotTest=true` in root `gradle.properties` and `experimentalProperties["android.experimental.enableScreenshotTest"] = true` in the module `android {}` block. The plugin reads the global flag when applied. With it, ktlint 14.2.0 fails in `:app` with `Cannot add task 'runKtlintCheckOverAndroidTestSourceSet' as a task with that name already exists`. The documented setup has no newer ktlint plugin. Roborazzi supports the regular `test` source set and Robolectric without experimental AGP flags. Revisit AGP test suites after upgrading to AGP 9.5.0-alpha03 or later.

## Related tasks

| Task | Scope |
|---|---|
| [FM-111](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/111) | Compose screens, `core:uikit` and `*FeatureImpl` tests |
| [FM-112](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/112) | Roborazzi screenshots |
| [FM-107](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/107) | Room migrations and `MigrationTestHelper` |
| [FM-83](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/83) | Instrumentation and CI emulator |
| [FM-135](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/135) | Coverage and Kover filters |

## Key files

| File | Role |
|---|---|
| [build.gradle.kts](../build.gradle.kts) | Kover exclusions and `minLineCoverage` |
| [gradle/libs.versions.toml](../gradle/libs.versions.toml) | `unit-test` bundle |
| [coverage action](../.github/actions/coverage/action.yml) | Reports, summary and gate |
| [build-logic/convention](../build-logic/convention/) | Test dependencies and TestKit tests |
