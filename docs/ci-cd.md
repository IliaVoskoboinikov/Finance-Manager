# CI/CD

**English** · [Русский](ci-cd.ru.md)

The `agent-checks` job in `ci.yml` tests the board and Codex hooks even for documentation changes. See [verification](agents/release-process.md).

This guide covers GitHub Actions triggers, checks, artifacts, reports and secrets. Workflows invoke Gradle. Coverage thresholds, static analysis, architecture checks, signing and versioning live in `build.gradle.kts` and `build-logic`. Shared steps use composite actions in `.github/actions/*`.

## Overview

```mermaid
flowchart TD
    pr["pull_request<br/>(any branch)"] --> ci["ci.yml — CI<br/>project checks"]
    pushM["push to master"] --> ci
    pr --> sec["security.yml<br/>gitleaks + dependency-review"]
    pushM --> sec
    pushM --> dep["dependency-submission.yml<br/>dependency graph → GitHub"]
    pushT["push to tests/**"] --> cdt["cd_tests.yml — App test"]
    pushR["push to releases/**"] --> cdr["cd_release.yml — App release"]
    cdr --> sec
    cdr -->|"quality gate<br/>(workflow_call)"| ci
    ci -->|"workflow_run<br/>(successful push to master)"| pages["pages.yml — Pages"]
    pages --> art6["Site: navigation map,<br/>preview gallery and Aalekh"]
    wd["workflow_dispatch"] -.-> cdt
    wd -.-> cdr

    ci --> art1["Debug APK and reports:<br/>Kover, Lint, Detekt, KtLint,<br/>Ruler, module graph, build time,<br/>dependency analysis, navigation map"]
    sec --> art4["Secret and vulnerable<br/>dependency alerts"]
    dep --> art5["Dependabot alerts,<br/>input for dependency-review"]
    cdt --> art2["APK debug →<br/>Telegram + Firebase App Distribution"]
    cdr --> art3["APK + AAB (signed) →<br/>Telegram + Google Play (internal, draft)<br/>+ GitHub release draft"]
```

| Workflow | File | Purpose |
|---|---|---|
|  **CI** | [`.github/workflows/ci.yml`](../.github/workflows/ci.yml) | Build, tests, coverage, analysis, size, module and navigation graphs, dependency health. |
|  **Security** | [`.github/workflows/security.yml`](../.github/workflows/security.yml) | Gitleaks and dependency review on PRs. |
|  **Dependency submission** | [`.github/workflows/dependency-submission.yml`](../.github/workflows/dependency-submission.yml) | Submit the graph for Dependabot. APK dependencies use `runtime` and tooling uses `development`. See [vulnerabilities](./dependency-vulnerabilities.md). |
|  **Board** | [`.github/workflows/board.yml`](../.github/workflows/board.yml) | `feature/FM-N-…` → In Progress, PR → In Review, weekly Telegram digest. See [task board](./task-tracking.md). |
|  **CI failure** | [`.github/workflows/ci-failure.yml`](../.github/workflows/ci-failure.yml) | Open `ci-failure` issues on failing `master` and close them on recovery. |
|  **App test** | [`.github/workflows/cd_tests.yml`](../.github/workflows/cd_tests.yml) | Distribute debug builds. |
|  **App release** | [`.github/workflows/cd_release.yml`](../.github/workflows/cd_release.yml) | Signed APK and AAB, Google Play and GitHub drafts. |
|  **Pages** | [`.github/workflows/pages.yml`](../.github/workflows/pages.yml) | Publish navigation, previews and Aalekh after successful master CI. |

[Renovate](../.github/renovate.json5) reads `gradle/libs.versions.toml`, `gradle-wrapper.properties` and action versions. It groups related updates (Kotlin, KSP and Hilt, AndroidX Compose, Firebase) and opens weekly PRs. Static analysis patches and minor action updates merge automatically. Major upgrades require the Dependency Dashboard. Install the Mend Renovate GitHub App.

CodeRabbit reviews all ready PRs and updates reviews after pushes. Its GitHub App is free for public repositories. Renovate PRs have dedicated rules for breaking changes, compatibility and known constraints. `renovate[bot]` has a seat. CI remains the gate. Renovate waits for CodeRabbit status but comments do not block automerge.

| Source | Purpose |
|---|---|
|  [`.coderabbit.yaml`](../.coderabbit.yaml) | Bot settings, PR summary format, `path_instructions` and pre-merge checks for schema versions, modules and paired `values` and `values-ru` strings. CI handles `.nav` via `navCheck`. |
|  [`.github/copilot-instructions.md`](../.github/copilot-instructions.md) | Severity, exclusions, deliberate choices and invariants for both CodeRabbit and Copilot. |
|  [`docs/agents/*.md`](./agents/) | Area guides used as code guidelines. |

Disable duplicate bot checks for detekt, gitleaks and osvScanner. markdownlint, languagetool and yamllint are disabled because of Russian documentation and long YAML lines. Enable actionlint, zizmor and shellcheck for workflow and script checks. Avoid backticks, `${…}` and backslashes in `.coderabbit.yaml` instruction text.

Gradle workflows share these settings.

```yaml
env:
  gradleFlags: --parallel --stacktrace --no-configuration-cache --no-daemon
  API_TOKEN: ${{ secrets.API_TOKEN }}
  GOOGLE_SERVICES_JSON: ${{ secrets.GOOGLE_SERVICES_JSON }}
```

Disposable runners use `--no-configuration-cache` and `--no-daemon`. [init-gradle](../.github/actions/init-gradle/action.yaml) installs JDK 21 in all jobs. Previously `nav-graph` overrode JDK 17 with 21 for Layoutlib, reducing cache reuse. Bytecode targets Java 11 (`Const.JAVA_VERSION`).

## CI (`ci.yml`)

Triggers include `pull_request`, pushes to `master` and `workflow_call` from [release](#cd-release-cd_releaseyml). Branch pushes would duplicate PR runs because `github.ref` and concurrency groups differ. A `releases/**` push could cancel the release gate sharing its group. `cancel-in-progress` cancels obsolete runs except on master.

`release-gate: true` bypasses `changes` and runs full `test`. It skips advisory `dependency-analysis`, which can take half an hour, and `build-release` because `build-apk` and `build-aab` already sign the release.

`agent-checks` always runs. [dorny/paths-filter](https://github.com/dorny/paths-filter) in `changes` skips Gradle for `**/*.md` and `docs/**` only. PRs use the API (`pull-requests: read`), pushes use `git diff` against the previous commit. Job-level filtering lets skipped checks count as passed. Workflow-level `paths-ignore` would leave required checks waiting indefinitely. `code != 'false'` runs checks even if `changes` fails with no output. `security.yml` scans Markdown too.

Thirteen checks depend only on `changes`. Twelve block merging. `dependency-analysis` is advisory with `continue-on-error`.

| Job | Command or action | Checks | Reports |
|---|---|---|---|
|  `build-app` | `./gradlew assembleDebug` | Compilation | `debug-apk` and build timing summary |
|  `build-release` | `./gradlew :app:assembleRelease` with a disposable key | R8 and shrink rules. Skipped in release gate. | `r8-missing-rules` on failure |
|  `run-tests` | `./gradlew test` on master, `runAffectedUnitTests` on PRs | JVM, Robolectric and `:konsist` | Inline failures and `unit-tests-html` |
|  `check-dependency-guard` | `./gradlew :app:dependencyGuard` | Release classpath snapshot | — |
|  `dependency-analysis` | `./gradlew buildHealth` | Unused or incorrect dependencies. Advisory. | `dependency-analysis-report` and first 200 lines in summary |
|  `run-coverage` | [`actions/coverage`](../.github/actions/coverage/action.yml) | Kover threshold | `kover-coverage-html` and LINE/BRANCH summary |
|  `run-lint` | `./gradlew lint` | Android Lint and custom `:lint` rules | `lint-html` |
|  `run-detekt` | `./gradlew detekt --continue` | Kotlin and Compose rules | `detekt.html`, SARIF and Markdown summary |
|  `run-ktlint` | [`actions/ktlint`](../.github/actions/ktlint/action.yml) | Formatting and style | `ktlint-html-report`, SARIF and Markdown summary |
|  `check-app-size` | `./gradlew :app:analyzeDebugBundle` | Ruler app size | `ruler-report.html` |
|  `check-module-graph` | `./gradlew :app:assertModuleGraph` + `generateModulesGraphvizText` | Module boundaries | `all_modules.png` and DOT summary |
|  `check-architecture` | `./gradlew aalekhCheck` plus `aalekhReport` and PR `aalekhDiff` | Layers, isolation, cycles and metrics. See [Aalekh](./aalekh.md). | `aalekh-report`, SARIF and PR diff |
|  `nav-graph` | `./gradlew navCheck --continue` + [`actions/nav-graph`](../.github/actions/nav-graph/action.yml) | Navigation baselines `*/nav/*.nav`, map and `@Preview` gallery | `nav-graph-report` with PNG, HTML, `index.html` and summary of differences, screens and transitions |

### How individual jobs work

**`build-release`.** R8 and shrinking run only for release in `AndroidAppConventionPlugin`. Without this job missing classes and keep-rule errors surface only during publication. PRs never receive `JKS_KS`. `keytool -genkeypair` creates a disposable key in `$RUNNER_TEMP` and `-Pandroid.injected.signing.*` signs the test build without modifying `signingConfig`. Exclude `uploadCrashlyticsMappingFileRelease` via `-x`. R8 emits `missing_rules.txt` as `r8-missing-rules` for [review](./commands.md#local-release-build). Runtime reflection failures require actually launching the APK. Release runs in parallel because it shares little compilation work with debug.

**`run-coverage`.** The `coverage` action runs `:koverHtmlReportFull` and `:koverXmlReportFull`, then Python writes the XML summary to `$GITHUB_STEP_SUMMARY` before `:koverVerifyFull`. Reports survive gate failure. Only root `build.gradle.kts` defines `minLineCoverage` inside `kover { reports { verify { rule { minBound(...) } } } }`. See [testing](./testing.md).

**`run-detekt`.** `continue-on-error: true` allows reports to upload before `grep -q "<error"` on `detekt.xml` fails the job. SARIF uses `category: detekt`. The root task checks all modules with `detektPlugins(libs.detekt.compose)` and `Compose:` in `config/detekt/detekt.yml`. Compose rules 0.5+ require Detekt 2.x. With 1.23.x use 0.4 and limit Renovate below 0.5.0.

**`run-ktlint`.** `ktlintCheck --continue` collects module SARIF. `jq` merges it into `merged-ktlint.sarif`. [report-renderer](../.github/actions/report-renderer/action.yml) uses Pandoc for the Markdown report with module counts, files and lines.

**`check-module-graph`.** `:app:assertModuleGraph` runs `assertMaxHeight` (six edges) and `assertRestrictions` (regexes). [ModuleGraphConventionPlugin](../build-logic/convention/src/main/kotlin/ModuleGraphConventionPlugin.kt) prevents domain → data. Run `--rerun-tasks` locally after changing rules because configuration is not an input. [CheckConventionsPlugin](../build-logic/convention/src/main/kotlin/CheckConventionsPlugin.kt) runs at `projectsEvaluated` on every build. `soft.divan.check.conventions` throws `GradleException` on core → feature, feature API → impl or cross-feature impl dependencies.

**`nav-graph`.** `navCheck` uses the same KSP work needed for the report. A separate job would require another cold build. See [baselines](./nav-graph.md#baseline-nav).

```mermaid
flowchart LR
    setup["android-setup"] --> check["navCheck --continue<br/>(KSP only)"]
    check -->|"success / failure"| render["actions/nav-graph<br/>Layoutlib rendering"]
    render --> upload["upload nav-graph-report<br/>(if: always)"]
    check -.->|"result and diff"| summary["Step Summary"]
    render -.->|"screen and transition<br/>tables"| summary
```

Run `navCheck --continue` first in a separate Gradle invocation so flaky Layoutlib rendering cannot hide mismatches. The summary includes relative paths from “What went wrong”. Render with `if: success() || steps.nav-check.outcome == 'failure'` even after failed checks, except when setup fails. Upload with `if: always()`. Either step can fail the job. If navigation changed intentionally, run `./gradlew navDump` and commit `.nav`. Otherwise investigate missing or extra transitions.

**`run-tests`.** Master runs `./gradlew test`. [AffectedModuleDetector](https://github.com/dropbox/AffectedModuleDetector) compares against the master merge base for `runAffectedUnitTests` and includes reverse dependencies. Use `fetch-depth: 0`. Changes to `gradle/libs.versions.toml`, `build-logic`, root `*.gradle.kts` and `gradle.properties` trigger a full run through `pathsAffectingAllModules`. Run `:konsist` separately because it reads all sources. `mikepenz/action-junit-report` annotates failed tests.

**Dependencies.** Splitting jobs prevents an advisory failure from skipping the gate.

- [dependency-analysis](https://github.com/autonomousapps/dependency-analysis-gradle-plugin) checks unused dependencies, excessive `api` and undeclared transitive usage. `buildHealth` reports around 950 lines at `severity("warn")`. Resolve categories before promoting them to `fail`. The nonblocking job can run around 6,700 cold tasks. `IsolatedClassloaderWorker` allocates a classloader per item. To prevent `OutOfMemoryError: Metaspace`, replace `-XX:MaxMetaspaceSize=1g` and `--parallel` with `-XX:MaxMetaspaceSize=2g` and `--max-workers=2`. Locally use `--rerun-tasks` to avoid warm-cache skips.
- [dependency-guard](https://github.com/dropbox/dependency-guard) checks [releaseRuntimeClasspath.txt](../app/dependencies/releaseRuntimeClasspath.txt). Review all transitive changes before running `./gradlew :app:dependencyGuardBaseline`.

## Security (`security.yml`)

Runs from `cd_release.yml`, PRs and pushes to `master` or `releases/**`.

- `secret-scan` uses [gitleaks](https://github.com/gitleaks/gitleaks-action) with `fetch-depth: 0` to detect secrets even after removal. See [security rules](./agents/security.md). Keep `API_TOKEN`, `YANDEX_CLIENT_ID` and JWT out of source and keystore passwords in environment variables from `JKS_*`. A license is required for organizations. `jq` reports rule counts or rule, file and line from SARIF without `region.snippet`. Do not upload SARIF to Code Scanning. Closing alerts cannot revoke leaked credentials. Rotate the secret.
- `dependency-review` blocks high or greater vulnerabilities on PRs using the graph submitted by `dependency-submission.yml`.

## Task board (`board.yml`, `ci-failure.yml`)

See [task tracking](./task-tracking.md).

- [board.py](../.github/scripts/board.py) handles `branch-started` on `feature/FM-*` pushes, `pr-sync` on same-repository PRs and `digest` on Monday at 06:23 UTC or manually. Manual runs print by default. Avoid the top of the hour because scheduled events may be delayed or dropped.
- [ci_failure.py](../.github/scripts/ci_failure.py) reacts to CI and Security completion on master. `workflow_run` requires the default branch.
- `PROJECT_TOKEN` is a classic PAT with `project` scope for the personal board. Other operations use minimal Actions permissions (`pull-requests: write` and `issues: write`).
- `agent-checks` runs the script tests. Locally use `python3 -m unittest discover -s .github/scripts -p 'test_*.py'`.

## CD: test builds (`cd_tests.yml`)

Push to `tests/**` or use `workflow_dispatch`.

```mermaid
flowchart LR
    b["build-app<br/>:app:assembleDebug"] --> t["report-telegram<br/>APK to test thread"]
    b --> f["distribute-app-firebase<br/>Firebase App Distribution"]
```

`build-app` uploads `app-debug` once. Both distribution jobs download it. Telegram uses `continue-on-error: true`. Firebase targets `FIREBASE_GROUPS` and includes version, branch, commit message and run link.

## CD: release (`cd_release.yml`)

Push to `releases/**` or use `workflow_dispatch`. With `paths-ignore: '**.md'` a new branch pointing to an existing commit (e.g. `git push origin origin/master:refs/heads/releases/v.X.Y.Z`) may not trigger a run, as on `releases/v.0.2.0`. Check `gh run list --workflow cd_release.yml --branch releases/v.X.Y.Z` before using `gh workflow run cd_release.yml --ref releases/v.X.Y.Z` to avoid duplicate builds.

```mermaid
flowchart LR
    v["validate-version<br/>parse branch name"] --> apk["build-apk<br/>assembleRelease"]
    v --> aab["build-aab<br/>bundleRelease"]
    v --> gate["quality-gate<br/>ci.yml, release-gate: true"]
    v --> device["device-tests"]
    v --> scan["secret-scan"]
    device & scan --> tg & play & gh
    apk --> tg["report-telegram<br/>APK to release thread"]
    aab --> play["publish-play<br/>Google Play, track=internal, status=draft"]
    apk --> gh["github-release<br/>draft release: tag v.X.Y.Z,<br/>APK + AAB, generated changelog"]
    aab --> gh
    gate --> tg
    gate --> play
    gate --> gh
```

[Device tests](../.github/workflows/device-tests.yml) cover SQLCipher, Keystore and storage on API 30 and 36. They run Monday at 03:17 UTC, manually, on workflow or androidTest PR changes and before publication. Reports last seven days. Use `./gradlew :core:database:connectedDebugAndroidTest :core:security:connectedDebugAndroidTest :core:data:connectedDebugAndroidTest` locally. The manual device matrix is still required.

Telegram, Play and GitHub drafts depend on `device-tests`, [secret-scan](../.github/workflows/security.yml) and `quality-gate`. The first two receive no app secrets.

`quality-gate` invokes `ci.yml` with `release-gate: true` after `validate-version`. APK and AAB builds run concurrently. Any blocking failure skips `report-telegram`, `publish-play` and `github-release`. The caller must grant `security-events: write` for SARIF, `checks: write` for tests and `pull-requests: write` for the PR-only Aalekh comment. Missing permissions cause `startup_failure` without logs. Keep the caller in sync with CI. `secrets: inherit` passes `API_TOKEN` and `GOOGLE_SERVICES_JSON`.

`github-release` creates a draft with `generate_release_notes: true` from changes since the previous tag. A person publishes it. `validate-version` marks 0.x as `prerelease`. These are omitted from `releases/latest`, so README links to `releases` and uses `include_prereleases` for the badge.

`build-apk` and `build-aab` require Firebase via `google-services-required: 'true'` in `android-setup`. Other workflows allow missing configuration.

`validate-version` requires a `v.X.Y.Z` branch suffix, e.g. `releases/v.1.2.3`.

```
VERSION_NAME = X.Y.Z
VERSION_CODE = X * 1_000_000 + Y * 1_000 + Z
```

[AndroidAppConventionPlugin](../build-logic/convention/src/main/kotlin/AndroidAppConventionPlugin.kt) reads `-PversionCode` and `-PversionName` into `defaultConfig`. Local builds default to `0.0.1` and `1` from [Const.kt](../build-logic/convention/src/main/kotlin/Const.kt).

Decode base64 `JKS_KS` into ignored `app/release.jks`. [ConfigureBaseAndroid.kt](../build-logic/convention/src/main/kotlin/soft/divan/financemanager/ConfigureBaseAndroid.kt) reads `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD` from the environment only. Release enables `isMinifyEnabled` and `isShrinkResources`. `r0adkll/upload-google-play@v1` prepares an `internal` draft. Final publication is manual in Play Console.

## GitHub offline demo (`public-demo.yml`)

Pull requests build an unsigned APK for the separate `soft.divan.financemanager.demo.public`
package. The workflow checks R8, Lint, alignment and the final manifest. The 30-minute
build timeout allows for a cold cache. Signing requires a manual run on master after
Security and Android device tests pass. Specify the version and increase the version code.
Configure the protected `public-demo` environment with a permanent key, passwords, alias
and certificate fingerprint as described in the [build instructions](../app/README.MD#public-offline-demo).

The `unsigned-demo` artifact passes the APK between jobs. The `signed-demo` artifact contains
`Finance-Manager-Demo.apk` and `SHA256SUMS`. The workflow leaves release publication to a
separate step. The next Pages deployment copies the English and Russian demo privacy policy
from `.github/pages/demo-privacy.html`.

## Pages (`pages.yml`)

The [project site](https://iliavoskoboinikov.github.io/Finance-Manager/) hosts the [landing page](../.github/pages/index.html), `nav-graph/` and `architecture/`. After successful master CI, `workflow_run` downloads `nav-graph-report` and `aalekh-report` and uses `actions/deploy-pages` without rebuilding. Deployment failures stay separate from CI. Manual runs select the latest successful master push with both artifacts.

Only accept pushes from this repository because a fork PR could also use a branch called master. Docs-only changes skip reports. Set Settings → Pages → Source to GitHub Actions.

## Composite actions

| Action | Purpose |
|---|---|
|  [`android-setup`](../.github/actions/android-setup/action.yml) | Checkout, `init-gradle` and `create-google-services`. Pass `google-services-required`. Run before downloading artifacts because checkout runs `git clean`. |
|  [`init-gradle`](../.github/actions/init-gradle/action.yaml) | Temurin 21, `gradle/actions/setup-gradle` and `chmod +x gradlew`. |
|  [`create-google-services`](../.github/actions/create-google-services/action.yml) | Decode `GOOGLE_SERVICES_JSON` to `app/google-services.json`. Warn when absent (`missingGoogleServicesStrategy = WARN`). Fail with `required: true`. |
|  [`coverage`](../.github/actions/coverage/action.yml) | Kover reports, summary and `koverVerifyFull`. |
|  [`ktlint`](../.github/actions/ktlint/action.yml) | `ktlintCheck`, SARIF merge and Markdown report. |
|  [`report-renderer`](../.github/actions/report-renderer/action.yml) | Pandoc HTML with light and dark themes. |
|  [`build-time-report`](../.github/actions/build-time-report/action.yaml) | Convert `build-time-tracker` CSV via `csv2md.sh`. |
|  [`draw-graph`](../.github/actions/draw-graph/action.yaml) | Graphviz DOT to PNG. |
|  [`nav-graph`](../.github/actions/nav-graph/action.yml) | Map and `@Preview` gallery, `index.html` and summary tables. `navCheck` runs separately. |
|  [`send-file-tg`](../.github/actions/send-file-tg/action.yaml) | Telegram `sendDocument` with thread support, `env:` and `--form-string` for plain text captions. |
|  [`send-message-tg`](../.github/actions/send-message-tg/action.yml) | Telegram `sendMessage` via `env:` with plain text and thread support. |

## Secrets

Repository secrets are used without environment protection rules.

| Secret | Workflow | Purpose |
|---|---|---|
|  `API_TOKEN` | All | Backend token in `:core:network`, locally `local.properties`. |
|  `GOOGLE_SERVICES_JSON` | All | Base64 Firebase config required only for `cd_release`. |
|  `JKS_KS` | `cd_release` | Base64 release keystore. |
|  `JKS_KS_PASS`, `JKS_ALIAS`, `JKS_KEY_PASS` | `cd_release` | Store password, alias and key password. |
|  `PLAY_SERVICE_ACCOUNT_JSON`, `PLAY_PACKAGE_NAME` | `cd_release` | Service account and application ID for Play Publishing API. |
|  `FIREBASE_APP_ID_DEBUG`, `FIREBASE_SERVICE_ACCOUNT`, `FIREBASE_GROUPS` | `cd_tests` | App Distribution. |
|  `TG_TOKEN`, `TG_CHAT_BUILD`, `TG_THREAD_TEST`, `TG_THREAD_RELEASE` | `cd_tests` and `cd_release` | Bot, chat and build threads. |
|  `PROJECT_TOKEN` | `board` and `ci-failure` | Expiring classic PAT with `project` scope. |
|  `TG_THREAD_BOARD` | `board` | Optional weekly digest thread. |

`YANDEX_CLIENT_ID` uses environment variables or `local.properties` via [app/build.gradle.kts](../app/build.gradle.kts). CI leaves the placeholder empty.

## Gradle configuration

| Tool | Configuration | Task |
|---|---|---|
|  Kover (coverage and gate) | Root `build.gradle.kts` | `koverHtmlReportFull`, `koverXmlReportFull`, `koverVerifyFull` |
|  Detekt (+ Compose rules `io.nlopez.compose.rules`) | Root `build.gradle.kts` and `config/detekt/detekt.yml` | `detekt` (XML, HTML, SARIF and Markdown) |
|  KtLint | `subprojects { … }` in root `build.gradle.kts` | `ktlintCheck` and `ktlintFormat` |
|  Android Lint + custom rules | Convention plugins and `:lint` | `lint` |
|  Ruler (app size) | [`RulerConventionPlugin`](../build-logic/convention/src/main/kotlin/RulerConventionPlugin.kt) | `:app:analyzeDebugBundle` |
|  Build time | [`BuildTimeTrackerConventionPlugin`](../build-logic/convention/src/main/kotlin/BuildTimeTrackerConventionPlugin.kt) | CSV in `app/build/reports/buildTimeTracker/` |
|  Architecture boundaries | [`CheckConventionsPlugin`](../build-logic/convention/src/main/kotlin/CheckConventionsPlugin.kt) | Every Gradle run |
|  Module graph | [`ModuleGraphConventionPlugin`](../build-logic/convention/src/main/kotlin/ModuleGraphConventionPlugin.kt) | `:app:assertModuleGraph` and `:app:generateModulesGraphvizText` |
|  Class-level architecture | module [`:konsist`](../konsist/README.md) | `:konsist:test` under `test` |
|  Dependency analysis | Root `build.gradle.kts` and convention plugins | `buildHealth` |
|  Navigation graph baseline | [`NavGraph.kt`](../build-logic/convention/src/main/kotlin/soft/divan/financemanager/NavGraph.kt) (`configureNavGraph()`), plugin `com.github.skydoves.navgraph` | `navCheck`, `navDump` and map export |
|  Release classpath snapshot | [`DependencyGuardConventionPlugin`](../build-logic/convention/src/main/kotlin/DependencyGuardConventionPlugin.kt) | `:app:dependencyGuard` and `:app:dependencyGuardBaseline` |
|  Affected modules | Root `build.gradle.kts` (AffectedModuleDetector) | `runAffectedUnitTests` |
|  Build performance | Root `build.gradle.kts` (Gradle Doctor) | Every Gradle run |
|  Build scan | `settings.gradle.kts` (Develocity) | `--scan -Pdevelocity.tos.agree=true` |
|  Version and signing | `AndroidAppConventionPlugin`, `ConfigureBaseAndroid`, `Const.kt` | `-PversionName`, `-PversionCode` and `signingConfigs` |

[Gradle Doctor](https://github.com/runningcode/gradle-doctor) reports cache misses, GC, `clean` dependencies and missing `JAVA_HOME`. `javaHome.failOnError = false` and disabled `disallowMultipleDaemons` keep these advisory. CI uses `--no-daemon`.

Build scans are off by default because they publish to `scans.gradle.com` and require acceptance of Gradle terms. The explicit opt-in command is `./gradlew assembleDebug --scan -Pdevelocity.tos.agree=true`.

## Local CI checks

```bash
./gradlew assembleDebug test koverVerifyFull lint detekt ktlintCheck :app:assertModuleGraph :app:dependencyGuard navCheck
./gradlew buildHealth
```

Run `buildHealth` separately because its additional tasks can exhaust the daemon during a full build. CI uses separate jobs. For faster feedback run `./gradlew :feature:<name>:impl:check` and run full checks before push.

## Limitations

- Thirteen cold builds lack shared build cache. Reuse existing jobs for checks like `navCheck`.
- Security covers Markdown and invalid release branches on `releases/**`. Release repeats the scan and waits for `secret-scan`, `device-tests` and `quality-gate`.
- Compose Preview screenshot tests are disabled. See [testing limitations](./testing.md#limitations).

## Related tasks

See [area:ci](https://github.com/IliaVoskoboinikov/Finance-Manager/issues?q=is%3Aissue%20is%3Aopen%20label%3Aarea%3Aci).

| Task | Issue |
|---|---|
|  [FM-71](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/71) | Missing explicit `permissions:` in `cd_tests.yml` and `cd_release.yml`. |
|  [FM-74](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/74) | Missing `YANDEX_CLIENT_ID` prevents Yandex sign-in. |
|  [FM-75](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/75) | `printVersionName` ignores `-PversionName`, affecting Telegram. |
|  [FM-77](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/77) | Tests run in `run-tests` and `run-coverage`. |

## Key files

| File | Role |
|---|---|
|  [`.github/workflows/ci.yml`](../.github/workflows/ci.yml) | Master, PR and release gates |
|  [`.github/workflows/cd_tests.yml`](../.github/workflows/cd_tests.yml) | Telegram and Firebase distribution |
|  [`.github/workflows/cd_release.yml`](../.github/workflows/cd_release.yml) | Signed release and Play |
|  [`.github/workflows/pages.yml`](../.github/workflows/pages.yml), [`.github/pages/`](../.github/pages/) | GitHub Pages |
|  [`.github/workflows/security.yml`](../.github/workflows/security.yml) | Gitleaks and dependency review |
|  [`.github/workflows/dependency-submission.yml`](../.github/workflows/dependency-submission.yml) | Dependabot graph |
|  [`.github/workflows/board.yml`](../.github/workflows/board.yml) | Board and digest |
|  [`.github/workflows/ci-failure.yml`](../.github/workflows/ci-failure.yml) | Failure issues |
|  [`.github/scripts/`](../.github/scripts/) | Board scripts and tests |
|  [`.github/renovate.json5`](../.github/renovate.json5) | Dependency and action updates |
|  [`.coderabbit.yaml`](../.coderabbit.yaml) | CodeRabbit settings |
|  [`.github/copilot-instructions.md`](../.github/copilot-instructions.md) | Review rules |
|  [`.github/actions/`](../.github/actions/) | Setup, reports and delivery |
|  [`konsist/`](../konsist/README.md) | Architecture tests |
|  [`app/dependencies/`](../app/dependencies/) | Release classpath |
|  [`build.gradle.kts`](../build.gradle.kts) | Kover, Detekt and KtLint |
|  [`build-logic/convention/`](../build-logic/convention/) | Version, signing, R8, Ruler, timing and architecture |
|  [`config/detekt/detekt.yml`](../config/detekt/detekt.yml) | Detekt rules |

## Demo verification

PRs, scheduled and manual runs execute the demo Compose test after storage tests. Both suites run even if one fails. `cd_release.yml` sets `storage-only: true` for ordinary releases. The demo test checks applicationId, the absence of INTERNET permission, account navigation and disabled Firebase initialization. See [offline demo](../app/README.MD#offline-demo).
