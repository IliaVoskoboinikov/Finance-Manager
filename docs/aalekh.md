# Aalekh — module graph architecture checks

**English** · [Русский](aalekh.ru.md)

[Aalekh](https://github.com/shivathapaa/Aalekh) reads the Gradle module graph during the build. It enforces the architecture contract, checks layers, feature isolation and reachability, and produces connectivity metrics and an interactive HTML report.

> See the [committed report](graphs/aalekh/index.html) and [module graph](graphs/aalekh/graph.md).

## Why add another graph check?

| Tool | Checks | Limits |
|---|---|---|
| `CheckConventionsPlugin` (build-logic) | Convention plugins and broad dependency rules on each run | No reports, metrics or PR diffs |
| `:app:assertModuleGraph` (jraska) | Graph height and forbidden edges by regex (`ModuleGraphConventionPlugin`) | No layers, reachability, metrics or reports |
| `buildHealth` (dependency-analysis) | Unused or incorrectly declared dependencies | No layer or direction checks |
| Aalekh | Layers, feature isolation, reachability, cycles, metrics, report and PR diff | — |

Aalekh declares rules and reports the exact dependency location (`file:line`).

## Layer model

Layers follow Clean Architecture. `canOnlyDependOn` lists the layers a module can depend on. Dependencies within a layer are always allowed. The first matching pattern determines the layer.

```mermaid
graph TD
    F["foundation<br/><small>:core:common · :core:security · :core:auth<br/>:core:feature-api · :core:workmanager<br/>:core:notifications · :core:logging-error</small>"]
    D["domain<br/><small>:core:domain</small>"]
    DA["data<br/><small>:core:data · :core:database · :core:network · :sync</small>"]
    U["ui<br/><small>:core:uikit</small>"]
    FE["feature<br/><small>:feature:** (:api + :impl)</small>"]
    A["app<br/><small>:app</small>"]

    A --> FE --> U --> DA --> D --> F
    A -.-> U
    A -.-> DA
    A -.-> D
    A -.-> F
    FE -.-> DA
    FE -.-> D
    FE -.-> F
    DA --> F
    U --> D
```

| Layer | Modules | Allowed dependencies |
|---|---|---|
| `foundation` | common, security, auth, feature-api, workmanager, notifications, logging-error | Unrestricted |
| `domain` | `:core:domain` (pure Kotlin) | foundation |
| `data` | `:core:data`, `:core:database`, `:core:network`, `:sync` | foundation, domain |
| `ui` | `:core:uikit` | foundation, domain, data |
| `feature` | `:feature:**` (`:api` contracts and `:impl` implementations) | foundation, domain, data, ui |
| `app` | `:app` | All preceding layers |
| `quality` | `:lint`, `:konsist` | Tooling only |

`foundation` omits `canOnlyDependOn` to avoid false positives such as `:core:auth` using `:core:network`. Specific reachability rules enforce the important invariants.

## Rules

All 13 checks pass at the documented snapshot. ERROR fails the build and WARNING prints a diagnostic.

| Rule | Severity | Meaning |
|---|---|---|
| `no-cyclic-dependencies` | ERROR | DAG, `preventRegression` blocks new cycles |
| `layer-dependency` | ERROR | Only permitted layer dependencies |
| `no-feature-to-feature` | ERROR | `:feature:*:impl` may depend on other features only through their APIs |
| `forbidden-transitive-dependency` | ERROR | No domain → app, common → feature or uikit → data, including transitively |
| `unreachable-module` | ERROR | Every `:feature:*:impl` is reachable from `:app` |
| `forbidden-dependency` | ERROR | No feature → `:app` or `:core:domain` → Android modules |
| `metric-regression` | ERROR | Structural metrics cannot regress relative to baseline |
| `max-graph-height` | WARNING | Longest chain ≤ 12 |
| `max-transitive-dependencies` | WARNING | At most 50 per module |
| `no-orphan-modules` | WARNING | No disconnected modules except tooling and containers |
| `uncovered-module` | WARNING | Every module belongs to a layer (`requireLayerForAllModules`) |

`featureIsolation { featurePattern = ":feature:*:impl" }` matches implementations only. An implementation may use another feature's API.

## Metrics at integration

66 modules, 154 production dependencies and no cycles.

| Metric | Value | Meaning |
|---|---|---|
| CCD (Lakos coupling) | 289 | Total coupling. Track changes over time. |
| NCCD | 0.85 | Around 1 indicates a tree. Below 1 indicates less coupling than a balanced tree. |
| Critical path | 7 modules | Limit on build parallelism |
| `:core:feature-api` impact | 50% | Most influential node, navigation contract |
| `:core:uikit` impact | 26% | Design system |
| God modules | 1 | `:app` in baseline |

## Versioned files

| File | Role | Update |
|---|---|---|
| `config/aalekh/aalekh-baseline.json` | Existing violations and metric thresholds | `./gradlew aalekhBaseline` after deliberate changes to violations |
| `config/aalekh/aalekh-snapshot.json` | Snapshot for `aalekhDiff` | `./gradlew aalekhSnapshot` after graph changes |
| `.aalekh/modules.json` | Module purpose, owner and layer | Manually for significant new modules |
| `docs/graphs/aalekh/index.html` | Interactive report | `aalekhReport` and `cp`, see [commands](./commands.md) |
| `docs/graphs/aalekh/graph.md` and `graph.ru.md` | Mermaid diagram | `aalekhMermaid` then `python3 .github/scripts/update_aalekh_graph.py` |

`baselineFile` and `snapshotFile` in `aalekh { }` override the plugin's root paths with `config/aalekh/`. The latest master report appears on [GitHub Pages](https://iliavoskoboinikov.github.io/Finance-Manager/architecture/) via `pages.yml`.

## CI

The blocking `check-architecture` job in [ci.yml](../.github/workflows/ci.yml) runs:

1. `aalekhCheck` as part of `check`. New ERROR violations fail the job. Existing ones are recorded in the baseline.
2. SARIF (`aalekh-results.sarif`) upload to GitHub Code Scanning for inline annotations.
3. `aalekhReport` for HTML and CSV artifacts.
4. `aalekhDiff` for a single updated PR comment describing architectural changes.

Only this job has `pull-requests: write`. Checkout uses `persist-credentials: false` because PR code runs before commenting. Comment steps use `continue-on-error` because forks and Dependabot have read-only tokens.

`openBrowserAfterReport` is disabled. Local logs show the report path (`open build/reports/aalekh/index.html`).

## Configuration

- Apply the settings variant in [settings.gradle.kts](../settings.gradle.kts). Gradle 9.x needs it because the project variant misses the configuration cache.
- The root [build.gradle.kts](../build.gradle.kts) contains one `aalekh { }` block with layers, `featureIsolation`, `teams`, `rules`, `forbid { }`, `qualityGates`, `temporalCoupling`, `affected` and `mermaid`.
- The [version catalog](../gradle/libs.versions.toml) defines `aalekh`. Repeat the version literal in `settings.gradle.kts` because its `plugins{}` block cannot access the catalog.

## Key files

| File | Role |
|---|---|
| [settings.gradle.kts](../settings.gradle.kts) | Settings plugin |
| [build.gradle.kts](../build.gradle.kts) | Architecture rules and metric gates |
| [.aalekh/modules.json](../.aalekh/modules.json) | Module purpose, owner and layer |
| [aalekh-baseline.json](../config/aalekh/aalekh-baseline.json) | Violations and metrics |
| [aalekh-snapshot.json](../config/aalekh/aalekh-snapshot.json) | Diff snapshot |
| [ci.yml](../.github/workflows/ci.yml) | `check-architecture` |
| [pages.yml](../.github/workflows/pages.yml) | GitHub Pages |
| [commands.md](./commands.md) | `aalekh*` commands |

## References

- [Plugin](https://github.com/shivathapaa/Aalekh) · [Documentation](https://github.com/shivathapaa/Aalekh/tree/main/docs) · [API](https://shivathapaa.github.io/Aalekh/api/)
- Compatibility: Gradle 9.0+, Kotlin 2.3+, AGP 9.1+, JDK 11/17/21. Project versions are Gradle 9.7.1, Kotlin 2.4.0 and AGP 9.4.1.
