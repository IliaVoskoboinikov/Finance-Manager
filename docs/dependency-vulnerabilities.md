# Dependency vulnerabilities (Dependabot)

**English** · [Русский](dependency-vulnerabilities.ru.md)

Where Dependabot alerts come from, where vulnerable dependency versions resolve and why some fixes use constraints. This guide lists active constraints and when to remove them.

## Alert sources

GitHub cannot interpret `libs.versions.toml` and convention plugins directly. [dependency-submission.yml](../.github/workflows/dependency-submission.yml) resolves all non-test Gradle configurations and submits the graph. Alerts therefore cover the APK and build tooling, including buildscript classpaths, lint, ktlint, detekt and KSP.

```mermaid
flowchart LR
    wf["dependency-submission.yml<br/>resolve all configurations"] --> g["graph → GitHub"]
    g --> rt["scope: runtime<br/>releaseRuntimeClasspath = APK"]
    g --> dev["scope: development<br/>plugins, lint, ktlint, detekt, KSP"]
    rt --> da["Dependabot alerts"]
    dev --> da
    ex["*Test(Compile|Runtime|LintChecks)Classpath"] -. excluded .-> g
```

- `DEPENDENCY_GRAPH_RUNTIME_INCLUDE_CONFIGURATIONS=releaseRuntimeClasspath` marks shipped dependencies as runtime. The `scope:runtime` filter identifies APK dependencies. Everything else is development.
- Besides `*TestCompileClasspath` and `*TestRuntimeClasspath`, exclude `*TestLintChecksClasspath`. AGP 9 inherits `testImplementation` there, previously including Robolectric, MockK and JUnit.
- Dependency Guard records APK classpaths in `app/dependencies/`. `dependency-review` blocks newly introduced vulnerabilities in PRs. See [CI/CD](./ci-cd.md).

## Remediation policy

1. Upgrade the parent library or plugin in `libs.versions.toml` when a fixed release is available.
2. If the parent is current, use a constraint instead of `force` or `resolutionStrategy`. It raises a version during resolution and lets later upgrades win.
3. Define versions under `Security constraints` in the catalog so Renovate can propose updates. Group `security-constraints-*` bundles by resolution location.
4. Current constraints apply to tooling only. Fix vulnerabilities in `releaseRuntimeClasspath` by upgrading the application dependency and reviewing the Dependency Guard diff.

## Where vulnerable versions resolve

Constraints only affect their own configuration.

| Location | Resolves | Constraint |
|---|---|---|
| Root `buildscript.classpath` | AGP, Kover, Ruler and other `plugins { … apply false }` | `buildscript { dependencies { constraints } }` in root `build.gradle.kts` |
| Each `androidLintTool` | Lint with separate classloader | Root `allprojects { configurations.matching { … } }` |
| `ktlint` in modules and build-logic | ktlint CLI | Root `subprojects { plugins.withId(ktlint) }` and build-logic `dependencies.constraints` |
| build-logic `buildscript.classpath` | KGP from `kotlin-dsl` | `buildscript` in `build-logic/convention/build.gradle.kts` |

## Constraint inventory

| Library | Previous → current | Introduced by | Advisories | Location | Remove when |
|---|---|---|---|---|---|
| bcprov/bcpkix/bcutil-jdk18on | 1.80.2 → 1.86 | AGP 9.4.1 / lint 32.4.1 → sdk-common | GHSA-9pwp, -qp49, -c3fc, -wg6q | classpath, androidLintTool | sdk-common requires ≥ 1.85 |
| commons-lang3 | 3.16.0 → 3.21.0 | AGP / lint → commons-compress 1.27.1 | GHSA-j288 | classpath, androidLintTool | commons-compress requires ≥ 3.18.0 |
| httpclient | 4.5.6 → 4.5.14 | lint → sdklib → httpmime | GHSA-7r82 | androidLintTool (classpath already has 4.5.14) | sdklib requires ≥ 4.5.13 |
| jose4j | 0.9.5 → 0.9.7 | AGP → bundletool 1.18.3 | GHSA-3677 | classpath | bundletool requires ≥ 0.9.6 |
| jdom2 | 2.0.6 → 2.0.6.1 | AGP → jetifier-processor | GHSA-2363 | classpath | AGP removes or upgrades Jetifier |
| freemarker | 2.3.32 → 2.3.35 | Kover 0.9.11 → intellij coverage-report | GHSA-27j2 | classpath | coverage-report requires ≥ 2.3.35 |
| snakeyaml | 1.30 → 2.7 | Ruler 2.0.0-beta-3 | GHSA-mjmj, -3mc7, -98wm, -9w3m, -c4r9, -hhhw, -w37g | classpath | Ruler requires ≥ 2.0 |
| logback-classic/core | 1.3.16 → 1.5.38 | ktlint-cli 1.8.0 | GHSA-jhq6, -p47f, -qqpg | ktlint | ktlint-cli requires ≥ 1.5.34 |
| kotlin-gradle-plugin | 2.4.0 → `libs.versions.kotlin` | `kotlin-dsl` (bundled Kotlin in Gradle 9.7.1) | GHSA-r937 | classpath build-logic | bundled Kotlin reaches project version (Gradle 9.8 — still 2.4.10) |

These libraries stay outside the APK. The vulnerable paths are unlikely to be reached in the build. Ruler reads YAML only from the unconfigured `ownershipFile`, Jetifier is disabled, Kover embeds templates and ktlint logs only to console. Constraints keep new alerts visible.

### Side effect: `kotlin-dsl` warning

The KGP constraint in build-logic produces `Unsupported Kotlin plugin version … Kotlin 2.4.0 … requested version 2.4.20`. The versions differ by a patch within 2.4. The build and TestKit tests pass. Remove the constraint when Gradle bundles Kotlin ≥ 2.4.20.

## Audit after updates

After upgrading AGP, Kover, Ruler, ktlint or Gradle check for redundant constraints. `./gradlew buildEnvironment` and `./gradlew :app:dependencies --configuration androidLintTool` show `X -> Y`. If the parent already requires at least the fixed version, the arrow disappears and the constraint and catalog entry can be removed.

Reproduce the full graph with the CI plugin `org.gradle:github-dependency-graph-gradle-plugin`, init script and `:ForceDependencyResolutionPlugin_resolveAllDependencies`. Check the resulting JSON against OSV (`POST https://api.osv.dev/v1/querybatch`, ecosystem `Maven`). Count unique package and advisory pairs to match Dependabot.

## Key files

| File | Role |
|---|---|
| [gradle/libs.versions.toml](../gradle/libs.versions.toml) | Security constraints, versions, libraries and bundles |
| [build.gradle.kts](../build.gradle.kts) | Buildscript classpath, `androidLintTool` and `ktlint` constraints |
| [build-logic/convention/build.gradle.kts](../build-logic/convention/build.gradle.kts) | KGP for `kotlin-dsl`, ktlint version and logback constraints |
| [dependency-submission.yml](../.github/workflows/dependency-submission.yml) | Graph configurations and scope |
| [releaseRuntimeClasspath.txt](../app/dependencies/releaseRuntimeClasspath.txt) | APK dependency snapshot |
