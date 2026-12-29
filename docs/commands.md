# Useful commands

**English** · [Русский](commands.ru.md)

Run these commands from the repository root. See [version catalog](../gradle/libs.versions.toml) and [Gradle Wrapper](../gradle/wrapper/gradle-wrapper.properties) for tool versions.

> See the [documentation index](README.md) for more detail and the [board](https://github.com/users/IliaVoskoboinikov/projects/5) for tasks and known issues.

## Contents

- [Environment and first launch](#environment-and-first-launch)
- [Build and installation](#build-and-installation)
- [Tests and coverage](#tests-and-coverage)
- [Style and static analysis](#style-and-static-analysis)
- [Architecture and module graph](#architecture-and-module-graph)
- [Navigation map (nav-graph)](#navigation-map-nav-graph)
- [App size and build time](#app-size-and-build-time)
- [Full CI checks](#full-ci-checks)
- [CI/CD workflows](#cicd-workflows)
- [Gradle flags and diagnostics](#gradle-flags-and-diagnostics)
- [Troubleshooting](#troubleshooting)
- [Emulator](#emulator)
- [ADB: device debugging](#adb-device-debugging)
- [Database](#database)
- [Report locations](#report-locations)

---

## Environment and first launch

### `local.properties`

Keep the file out of Git. The minimum keys are:

| Key | Purpose |
|---|---|
| `sdk.dir` | Android SDK path, populated by Android Studio |
| `API_TOKEN` | Backend token → `BuildConfig.API_TOKEN` in `:core:network` |
| `YANDEX_CLIENT_ID` | Yandex OAuth client ID → `manifestPlaceholders` in `:app` |

CI uses environment variables. `getSecret()` in `app/build.gradle.kts` and `core/network/build.gradle.kts` checks `System.getenv` first and then `local.properties`.

### `app/google-services.json`

Optional for local builds. Without it `com.google.gms.google-services` warns (`missingGoogleServicesStrategy = WARN` in `AndroidAppFirebaseConventionPlugin`). Firebase, Crashlytics and push notifications are unavailable. Git ignores the file. CI creates it from the database64 `GOOGLE_SERVICES_JSON` secret via [create-google-services](../.github/actions/create-google-services/action.yml). Without the secret the step is skipped and the release build (`cd_release.yml`) fails.

```bash
echo "$GOOGLE_SERVICES_JSON" | base64 --decode > app/google-services.json
```

### JDK

| Environment | JDK |
|---|---|
| Local | **21** for Gradle (`./gradlew --version` → `Launcher JVM: 21`) |
| CI | **21** (Temurin, [init-gradle](../.github/actions/init-gradle/action.yaml)) for all Gradle jobs |
| `navgraph` preview rendering (Layoutlib) | **21** only. JDK 17 throws `UnsupportedClassVersionError` and previews show “no preview”. |

```bash
./gradlew --version        # Gradle JVM
./gradlew javaToolchains   # Available JDKs
./gradlew --stop           # Stop daemons after changing JDK
```

### First build

```bash
./gradlew :app:installDebug
```

---

## Build and installation

| Command | Purpose |
|---|---|
| `./gradlew :app:assembleDebug` | Debug APK → `app/build/outputs/apk/debug/app-debug.apk` |
| `./gradlew :app:installDebug` | Build and install on the connected device or emulator |
| `./gradlew :app:uninstallDebug` | Uninstall debug build |
| `./gradlew :app:assembleRelease` | Release APK with R8, resource shrinking and signing |
| `./gradlew :app:bundleRelease` | Google Play AAB |
| `./gradlew :app:signingReport` | SHA-1 and SHA-256 fingerprints for Firebase and Yandex OAuth |
| `./gradlew -q :app:printVersionName` | Prints `Const.VERSION_NAME` without considering `-PversionName`. See [FM-75](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/75). |
| `./gradlew clean` | Remove `build/` |

### applicationId by build type

| Build type | applicationId |
|------------|---------------|
| `debug` | `soft.divan.financemanager.debug` (`applicationIdSuffix = ".debug"`) |
| `release` | `soft.divan.financemanager` |

Debug and release coexist on the device. Select the corresponding ID in `adb` commands.

### Local release build

Set the version through project properties or use the defaults `Const.VERSION_CODE` and `Const.VERSION_NAME`. Supply signing credentials through the environment.

```bash
KEYSTORE_PASSWORD=… KEY_ALIAS=… KEY_PASSWORD=… \
./gradlew :app:assembleRelease -PversionName=0.1.0 -PversionCode=1000
```

The build reads `app/release.jks`. Check the path with `./gradlew :app:signingReport`. A root-level `release.jks` is ignored. The CD workflow writes the `JKS_KS` secret to `app/`.

For local R8 verification, use a temporary key outside the project. The resulting APK is for testing only. Exclude `uploadCrashlyticsMappingFileRelease` to avoid uploading mapping data to Firebase. Run the entire block in Bash.

```bash
(
  set -e
  signing_dir=$(mktemp -d)
  trap 'rm -f "$signing_dir/test.p12"; rmdir "$signing_dir"' EXIT
  keytool -genkeypair -keystore "$signing_dir/test.p12" -storetype PKCS12 \
    -storepass android -keypass android -alias androiddebugkey -keyalg RSA \
    -keysize 2048 -validity 2 -dname "CN=Local Test"
  ./gradlew :app:assembleRelease -x :app:uploadCrashlyticsMappingFileRelease \
    -Pandroid.injected.signing.store.file="$signing_dir/test.p12" \
    -Pandroid.injected.signing.store.password=android \
    -Pandroid.injected.signing.key.alias=androiddebugkey \
    -Pandroid.injected.signing.key.password=android
)
```

When `:app:minifyReleaseWithR8` reports `Missing class …`, R8 writes suggestions in `app/build/outputs/mapping/release/missing_rules.txt`. Add the necessary rules to `app/proguard-rules.pro` with a comment explaining the missing class, for example `-dontwarn kotlinx.parcelize.Parcelize` for Yandex ID SDK. Test the scenario in a release build. CI runs `build-release` on code PRs, skipping changes limited to `*.md` and `docs/**`. On failure it uploads `r8-missing-rules`. See [CI jobs](ci-cd.md#how-individual-jobs-work).

CD derives the version from `releases/**v.X.Y.Z` (`VERSION_CODE = MAJOR*1000000 + MINOR*1000 + PATCH`). See [CI/CD](ci-cd.md).

---

## Tests and coverage

| Command | Purpose |
|---|---|
| `./gradlew testDebugUnitTest` | Android unit tests (JVM and Robolectric) |
| `./gradlew :core:domain:test :konsist:test :lint:test` | Pure JVM modules use `test` |
| `./gradlew :build-logic:convention:test` | Convention plugin tests in the included build, outside Kover |
| `./gradlew :feature:<name>:impl:check` | Tests, ktlint and lint for one module |

Run specific tests:

```bash
# Android module
./gradlew :feature:transaction:impl:testDebugUnitTest --tests "*TransactionViewModel*"

# JVM module (:core:domain, :lint)
./gradlew :core:domain:test --tests "*GetTransactionsByPeriodUseCase*"
```

Run SQLCipher, Android Keystore and storage instrumentation tests on an emulator. See [device-tests.yml](../.github/workflows/device-tests.yml) and [demo verification](../app/README.MD#offline-demo).

```bash
./gradlew :core:database:connectedDebugAndroidTest :core:security:connectedDebugAndroidTest :core:data:connectedDebugAndroidTest
```

### Coverage (Kover)

Keep the leading colon. `:koverVerifyFull` runs the root task and checks aggregate coverage. Without the colon Gradle runs the task in each module, where the root verification rule does not apply. CI uses the root task.

| Command | Purpose |
|---|---|
| `./gradlew :koverLogFull` | One `application line coverage: NN%` line for the project |
| `./gradlew :koverHtmlReportFull` | HTML → `build/reports/kover/htmlFull/index.html` |
| `./gradlew :koverXmlReportFull` | XML → `build/reports/kover/reportFull.xml` |
| `./gradlew :koverVerifyFull` | Fail below `minBound` |

Root [build.gradle.kts](../build.gradle.kts) defines thresholds and exclusions for generated code, `@Composable`, `*Activity` and `*FeatureImpl`. See [testing](testing.md).

---

## Style and static analysis

| Command | Purpose |
|---|---|
| `./gradlew --continue ktlintCheck` | Check formatting in all modules |
| `./gradlew --continue ktlintFormat` | Apply formatting |
| `./gradlew ktlintGenerateBaseline` | Generate a ktlint baseline |
| `./gradlew detekt` | Analyze the project in one aggregate task |
| `./gradlew detektBaseline` | Generate a baseline and configure its path in `detekt { baseline = … }` |
| `./gradlew lint` | Android Lint plus custom `:lint` rules such as `OldDate` |
| `./gradlew :app:lintDebug` | Check a single variant for faster feedback |
| `./gradlew lintFix` | Apply safe fixes |
| `./gradlew updateLintBaseline` | Update the Android Lint baseline |

See [Detekt configuration](../config/detekt/detekt.yml) and the `subprojects { … }` block in root `build.gradle.kts` for ktlint. See [coding style](agents/coding-style.md).

---

## Architecture and module graph

| Command | Purpose |
|---|---|
| Any Gradle run | `CheckConventionsPlugin` checks plugins and forbids core → feature, api → impl and impl → impl dependencies |
| `./gradlew :app:assertModuleGraph` | `ModuleGraphConventionPlugin` enforces six edges maximum and forbids domain → data, core/feature/sync → app, sync/core → feature and api → impl |
| `./gradlew :app:generateModulesGraphStatistics` | Module count, edge count, height and longest path |
| `./gradlew :app:generateModulesGraphvizText -Pmodules.graph.output.gv=docs/graphs/modules_prodget/all_modules` | DOT graph |
| `./gradlew projects` | Project tree |

Render DOT with Graphviz (`brew install graphviz`):

```bash
dot -Tpng docs/graphs/modules_prodget/all_modules -o docs/graphs/modules_prodget/all_modules.png
```

Inspect dependencies:

```bash
./gradlew :feature:transaction:impl:dependencies --configuration debugRuntimeClasspath
./gradlew :app:dependencyInsight --configuration debugRuntimeClasspath --dependency retrofit
```

AGP reports potentially redundant or missing dependencies. Review suggestions carefully because the heuristic may recommend removing BOMs.

```bash
./gradlew :app:analyzeDebugDependencies
cat app/build/intermediates/analyze_dependencies_report/debug/analyzeDebugDependencies/analyzeDependencies/dependenciesReport.json
```

See [modularization](modularization.md) and [modules](modules.md).

---

## Architecture: Aalekh

Aalekh checks layers, feature isolation, reachability, cycles and metrics beyond `assertModuleGraph`. Apply it in [settings.gradle.kts](../settings.gradle.kts) and configure `aalekh { }` in root [build.gradle.kts](../build.gradle.kts).

| Command | Purpose |
|---|---|
| `./gradlew aalekhReport` | Interactive `build/reports/aalekh/index.html` and `aalekh-metrics.csv` |
| `./gradlew aalekhCheck` | Fail on ERROR, part of `check` and blocking CI |
| `./gradlew aalekhExtract` | JSON → `build/tmp/aalekh/graph.json` |
| `./gradlew aalekhBaseline` | Record accepted violations in `config/aalekh/aalekh-baseline.json` |
| `./gradlew aalekhSnapshot` | Snapshot `config/aalekh/aalekh-snapshot.json` for diffs |
| `./gradlew aalekhDiff` | Compare against snapshot → `aalekh-diff.md` and PR comment |
| `./gradlew aalekhMermaid` | Graph → `aalekh-graph.mmd`, `.md` and `.dot` |
| `./gradlew aalekhDocs` | Markdown → `build/reports/aalekh/docs/` |
| `./gradlew aalekhMainSequence` | Abstractness, instability and distance → `aalekh-main-sequence.md` and `.json` |
| `./gradlew aalekhTemporal` | Change coupling and hotspots → `aalekh-temporal.md` and `.json` |
| `./gradlew aalekhAffected` | Affected modules and impact → `aalekh-affected.md` and `.json` |
| `./gradlew aalekhMetrics` | Custom `MetricProvider` values → `aalekh-custom-metrics.md` and `.json` |

Open the report manually:

```bash
open build/reports/aalekh/index.html
```

After an intentional change, run `./gradlew aalekhCheck`. Fix new violations or update the baseline only for accepted changes. For structural changes refresh the snapshot and committed reports.

```bash
./gradlew aalekhBaseline aalekhSnapshot       # Update baseline and snapshot
./gradlew aalekhReport aalekhMermaid          # Regenerate report and diagram
cp build/reports/aalekh/index.html    docs/graphs/aalekh/index.html
python3 .github/scripts/update_aalekh_graph.py
# Commit: config/aalekh/*.json, docs/graphs/aalekh/**
```

See the [report](graphs/aalekh/index.html), [graph](graphs/aalekh/graph.md) and [Aalekh guide](aalekh.md).

---

## Navigation map (nav-graph)

`compose-nav-graph` reads `@NavDestination`, `@NavEdge` and `@NavPreview`.

| Command | Purpose |
|---|---|
| `./gradlew navCheck` | Required after navigation changes. Compare against `*/nav/*.nav` in CI `nav-graph`. |
| `./gradlew navDump` | Refresh and commit `.nav` baselines |
| `./gradlew :app:aggregateNavGraph` | Merge graphs → `app/build/navgraph-aggregated/nav-graph.json` |
| `./gradlew :app:exportNavGraphHtml` | Interactive HTML → `app/build/navgraph/` |
| `./gradlew :app:exportNavGraphImage` | PNG → `app/build/navgraph/` |
| `./gradlew :app:exportPreviewGalleryHtml` | HTML gallery → `app/build/navgallery/` |
| `./gradlew :app:exportPreviewGalleryImage` | PNG gallery → `app/build/navgallery/` |
| **`./gradlew :app:exportNavGraphToDocs`** | Export map and gallery to `docs/graphs/nav_graph/` for commit |

Thumbnail rendering requires JDK 21. Override JDK 17 for one invocation on macOS:

```bash
JAVA_HOME=$(/usr/libexec/java_home -v 21) ./gradlew :app:exportNavGraphToDocs
```

Annotate new screens, run `./gradlew navDump`, commit `.nav` and refresh the exported documentation. See [graph generation](nav-graph.md) and [Navigation 3](navigation3.md).

---

## App size and build time

| Command | Purpose |
|---|---|
| `./gradlew :app:analyzeDebugBundle --no-configuration-cache` | Ruler → `app/build/reports/ruler/debug/report.html` and `report.json` |
| `./gradlew :app:assembleDebug` | Task timings → `app/build/reports/buildTimeTracker/build.csv` |
| `./gradlew :app:assembleDebug --profile` | HTML profile → `build/reports/profile/` |

Ruler requires `--no-configuration-cache` to avoid `error writing value of type 'kotlin.SynchronizedLazyImpl'`. CI uses that flag.

---

## Full CI checks

CI covers debug and release builds, tests, coverage, lint, Detekt, ktlint, dependency and graph checks, app size, timings and navigation.

```bash
./gradlew assembleDebug testDebugUnitTest :core:domain:test :konsist:test :lint:test \
          :koverVerifyFull lint detekt ktlintCheck navCheck :app:assertModuleGraph aalekhCheck
```

For R8 run the [local release build](#local-release-build) with disposable signing. For a single affected module:

```bash
./gradlew :feature:<name>:impl:check ktlintCheck detekt
```

To reproduce CI flags:

```bash
./gradlew <task> --parallel --stacktrace --no-configuration-cache --no-daemon
```

See [CI/CD](ci-cd.md).

---

## CI/CD workflows

| Workflow | Trigger | Purpose |
|---|---|---|
| [ci.yml](../.github/workflows/ci.yml) | Push to master, PR, `workflow_call` from `cd_release.yml` | Build and quality gates. Documentation-only changes skip code jobs. |
| [board.yml](../.github/workflows/board.yml) | `feature/FM-*` pushes and PR events | Board statuses and weekly digest |
| [cd_tests.yml](../.github/workflows/cd_tests.yml) | Push to `tests/**` | Debug distribution via Firebase |
| [cd_release.yml](../.github/workflows/cd_release.yml) | Push to `releases/**` ending in `v.X.Y.Z` | Signed APK and AAB, Play draft, Telegram report and GitHub release draft |
| [pages.yml](../.github/workflows/pages.yml) | Successful master push CI via `workflow_run` | Navigation and Aalekh reports on GitHub Pages |

A release branch pointing at an existing commit may not trigger a run because of `paths-ignore`. Check the run list before manually dispatching to avoid duplicate releases.

```bash
# Start the release pipeline for 1.2.3
git push origin HEAD:releases/v.1.2.3

# A branch pointing at an existing commit may not trigger a release.
# Check for an existing run before manual dispatch.
# Otherwise the release will build twice.
gh run list --workflow cd_release.yml --branch releases/v.1.2.3
gh workflow run cd_release.yml --ref releases/v.1.2.3
```

---

## Gradle flags and diagnostics

| Command | Purpose |
|---|---|
| `./gradlew --stop` | Stop daemons after JDK changes or errors |
| `./gradlew clean` | Remove `build/` |
| `--continue` | Continue after failures, useful for `ktlintCheck` and `detekt` |
| `--offline` | Build offline |
| `--no-configuration-cache` | Disable configuration caching for incompatible plugins such as Ruler |
| `--rerun-tasks` | Ignore up-to-date checks and build cache |
| `--refresh-dependencies` | Refresh dependencies |
| `--profile` | Generate HTML profile |
| `-Pmodules.graph.output.gv=…` | DOT output path |
| `-PversionName=` / `-PversionCode=` | Set version in `AndroidAppConventionPlugin` |
| `./gradlew tasks --all` | List all tasks |
| `./gradlew :app:tasks` | List app tasks by group |
| `./gradlew help --task <task>` | Task description and modules |
| `./gradlew properties` | Project properties |
| `./gradlew buildEnvironment` | Daemon JDK and plugin dependencies |
| `./gradlew :app:kotlinDslAccessorsReport` | Type-safe Kotlin DSL accessors |

See [version catalog](../gradle/libs.versions.toml) and [convention plugins](../build-logic/).

---

## Troubleshooting

```bash
./gradlew --stop                                   # 1. Stop daemons
./gradlew <task> --no-configuration-cache          # 2. Disable configuration cache
./gradlew clean <task>                             # 3. Clean module or project build
./gradlew <task> --refresh-dependencies            # 4. Refresh dependencies
rm -rf .gradle build */build                       # 5. Local project cache
```

| Symptom | Report |
|---|---|
| Configuration cache failure | `build/reports/configuration-cache/**/configuration-cache-report.html` |
| Build warnings and problems | `build/reports/problems/problems-report.html` |
| R8 release failure | `app/build/outputs/mapping/release/missing_rules.txt` |

---

## Emulator

Locate `emulator` under the Android SDK (`sdk.dir` in `local.properties`). The default macOS path is `~/Library/Android/sdk`.

```bash
EMU=~/Library/Android/sdk/emulator/emulator
$EMU -list-avds                                    # List AVDs
$EMU -avd Pixel_7 -no-snapshot-save -no-boot-anim & # Start in background
adb wait-for-device                                 # Wait for device
adb shell getprop sys.boot_completed                # "1" = System booted
adb emu kill                                        # Stop emulator
```

---

## ADB: device debugging

For release, use `soft.divan.financemanager` instead of the debug package.

```bash
PKG=soft.divan.financemanager.debug
```

### Installation and launch

```bash
adb devices -l                                 # List devices
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n $PKG/soft.divan.financemanager.presenter.MainActivity
adb shell am force-stop $PKG
adb shell pm clear $PKG                        # Clear database, DataStore and PIN
adb shell dumpsys package $PKG | grep -E "versionName|versionCode"
adb uninstall $PKG
```

### Logs

```bash
adb logcat -c                                            # Clear buffer
adb logcat --pid=$(adb shell pidof -s $PKG)              # App process only
adb logcat --pid=$(adb shell pidof -s $PKG) "*:E"        # Errors only
adb logcat -d -s SyncWorker WM-WorkerWrapper             # One snapshot by tag
```

Quote `"*:E"` in zsh to prevent glob expansion.

### App data

```bash
adb shell run-as $PKG ls databases              # finance_manager_db.db (+ -wal, -shm)
adb shell run-as $PKG ls files/datastore        # session/token/sync/haptics/languages/currency…
adb shell run-as $PKG ls shared_prefs           # PIN hash storage (feature:security)
```

Files are created on demand. The database appears after access and `*_preferences.preferences_pb` after the first write. `CryptoManager` protects JWTs and PIN hashes with AES/GCM and Keystore.

### Synchronization and WorkManager

Inspect work with built-in diagnostics.

```bash
adb logcat -c
adb shell am broadcast -a "androidx.work.diagnostics.REQUEST_DIAGNOSTICS" -p $PKG
adb logcat -d -s WM-DiagnosticsWrkr
```

Check `Job Id`, `State` and `Unique Name` for `SyncPeriodicWork`, `SyncOneTimeWork` and `InactivityNotificationWork`. Use the current job ID, for example 10. The `-n androidx.work.systemjobscheduler` namespace is required. IDs change on reinstall.

```bash
adb shell cmd jobscheduler run -f -n androidx.work.systemjobscheduler $PKG 10
adb logcat -d -s WM-WorkerWrapper SyncWorker
```

Test Doze:

```bash
adb shell dumpsys deviceidle force-idle
adb shell dumpsys deviceidle unforce
```

Test offline operation:

```bash
adb shell svc wifi disable && adb shell svc data disable
adb shell svc wifi enable  && adb shell svc data enable
```

### Notifications

`finance_manager_general` is created on first use.

```bash
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS      # API 33+, No dialog
adb shell dumpsys package $PKG | grep POST_NOTIFICATIONS           # granted=true?
adb shell dumpsys notification --noredact | grep -A4 finance_manager_general
```

Run `InactivityNotificationWork` through `cmd jobscheduler run` to test the reminder without waiting.

### UI: theme, language, font and screenshots

```bash
adb shell cmd uimode night yes                                  # Dark theme (night no to revert)
adb shell cmd locale set-app-locales $PKG --locales ru-RU        # App language (API 33+)
adb shell cmd locale get-app-locales $PKG
adb shell cmd locale set-app-locales $PKG --locales ""           # Reset to system language
adb shell settings put system font_scale 1.3                     # Font scale (1.0 to revert)
adb exec-out screencap -p > screen.png                           # Screenshot
adb shell screenrecord /sdcard/demo.mp4                          # Record screen (Ctrl+C to stop)
adb pull /sdcard/demo.mp4
```

See [synchronization](synchronization.md) and [notifications](notifications.md).

---

## Database

`SeedDatabaseCallback` seeds categories when creating `finance_manager_db.db`. [SQLCipher](encryption.md) encrypts the database, so ordinary `sqlite3` reports `file is not a database`. Only L0 stores `open_key` in the keyset. L1 and L2 use non-exportable Keystore protection.

```bash
PKG=soft.divan.financemanager.debug
# L0 key from keyset (base64 → hex)
adb exec-out run-as $PKG cat no_backup/security/keyset.preferences_pb | strings | grep -A1 open_key
adb exec-out run-as $PKG cat databases/finance_manager_db.db     > fm.db
adb exec-out run-as $PKG cat databases/finance_manager_db.db-wal > fm.db-wal
sqlcipher fm.db "PRAGMA key = \"x'<64 hex>'\";" ".tables"   # account categories currency transactions …
```

See [schema](bd.md).

---

## Report locations

| Report | Path |
|---|---|
| Coverage (HTML) | `build/reports/kover/htmlFull/index.html` |
| Coverage (XML) | `build/reports/kover/reportFull.xml` |
| Detekt | `build/reports/detekt/detekt.html` plus XML, SARIF and Markdown |
| Ktlint | `<module>/build/reports/ktlint/**` |
| Android Lint | `<module>/build/reports/lint-results-debug.html` |
| Unit tests | `<module>/build/reports/tests/testDebugUnitTest/index.html` |
| App size (Ruler) | `app/build/reports/ruler/debug/report.html` |
| Build time | `app/build/reports/buildTimeTracker/build.csv` |
| Build profile (`--profile`) | `build/reports/profile/profile-<date>.html` |
| Configuration cache issues | `build/reports/configuration-cache/**/configuration-cache-report.html` |
| Build issues (Gradle) | `build/reports/problems/problems-report.html` |
| Missing R8 rules | `app/build/outputs/mapping/release/missing_rules.txt` |
| Navigation map | `app/build/navgraph/`, `app/build/navgallery/` and `docs/graphs/nav_graph/` |
| Architecture (Aalekh) | `build/reports/aalekh/index.html`, `aalekh-results.sarif`, `aalekh-metrics.csv` and `docs/graphs/aalekh/` |
| APK / AAB | `app/build/outputs/apk/` and `app/build/outputs/bundle/` |

---

## Further reading

- [Documentation index](README.md)
- [Project rules](../AGENTS.md)
- [Task board](https://github.com/users/IliaVoskoboinikov/projects/5) and [workflow](task-tracking.md)
- [CI/CD checks and secrets](ci-cd.md)
