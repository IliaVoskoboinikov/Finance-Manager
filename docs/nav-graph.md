# Navigation map (compose-nav-graph)

**English** · [Русский](nav-graph.ru.md)

Each of the 17 `feature:*:impl` modules registers its own `NavEntry` screens and navigates to other features through `Navigator.goTo(OtherKey)`. See [Navigation 3](./navigation3.md). This isolates modules but makes it difficult to find all paths to `TransactionKey` without searching every `:impl`.

[compose-nav-graph](https://github.com/skydoves/compose-nav-graph) generates the graph from annotations at build time without launching the app or emulator. Outputs include JSON, interactive HTML, PNG and an Android Studio panel with rendered `@Preview` thumbnails.

## How it works

| Component | Artifact | Purpose |
|---|---|---|
| Annotations | `com.github.skydoves:compose-nav-graph-annotations` | `@NavDestination`, `@NavEdge`, `@NavGraphRoot` and `@NavPreview` describe the graph in screen code |
| KSP processor | `com.github.skydoves:compose-nav-graph-ksp` | Reads annotations and writes `nav-graph.json` to KSP resources |
| Gradle plugin | `com.github.skydoves.navgraph` | Adds both dependencies, renders Layoutlib previews, merges graphs and supplies `generateNavGraph`, `navDump` and export tasks |
| IDE plugin | Compose Navigation Graph in JetBrains Marketplace | Shows the graph and gallery in View → Tool Windows → NavGraph Graph |

Gradle adds annotations and the processor automatically through `autoDependencies`.

### Build pipeline

```mermaid
flowchart LR
    subgraph Module["feature:*:impl (×17) and :app"]
        SRC["Screens with @NavDestination /<br/>@NavEdge / @NavPreview"]
        KSP["kspDebugKotlin<br/>(compose-nav-graph-ksp)"]
        JSON["nav-graph.json<br/>nodes, edges, arguments"]
        RENDER["renderNavGraphLayoutlib<br/>render @NavPreview"]
        PNG["thumbs/*.png"]
        MERGE["mergeNavGraph<br/>graph and previews"]
        SRC --> KSP --> JSON --> MERGE
        SRC --> RENDER --> PNG --> MERGE
    end

    MERGE -->|"configuration<br/>navgraphGraphElements"| AGG

    subgraph App[":app"]
        AGG["aggregateNavGraph"]
        OUT["nav-graph.json<br/>21 nodes, 22 edges"]
        HTML["nav-graph.html / .png"]
        IDE["NavGraph Graph panel"]
        AGG --> OUT --> HTML
        OUT --> IDE
    end
```

The graph adds no module dependencies. Each module publishes `nav-graph.json` via `navgraphGraphElements`. `:app` merges artifacts from existing `implementation` dependencies. Modules without annotations publish empty graphs.

### Where nodes and edges come from

The processor searches for `androidx.navigation3.runtime.NavKey` implementations. Without `NavKey` on the classpath it returns an empty graph.

- `@NavDestination(route = XKey::class)` on a `@Composable` function creates a node with the route name, module, function FQN, file, line and key properties such as `TransactionKey(isIncome: Boolean, transactionId: String?)`. The IDE uses the location to open the code.
- `@NavEdge(to = ...)` creates an edge. The source comes from the same function's `@NavDestination`. Hosts specify `from` explicitly.
- `@NavGraphRoot` marks the start destination.
- `@NavPreview(route = ...)` alongside `@Preview` lets Layoutlib render PNGs at build time.

An edge can target a node without `@NavDestination`. `@NavPreview` independently links a thumbnail to the route. `ProfileAuthKey` shares `AuthScreen` and has its own thumbnail.

## Project integration

Annotate screens in `:impl`. The `HistoryKey → TransactionKey` edge requires both keys. The implementation already calls `goTo(TransactionKey(...))`. Annotating `:api` would introduce forbidden dependencies and fail `assertModuleGraph`.

```kotlin
// feature/history/impl/.../HistoryScreen.kt
@NavDestination(route = HistoryKey::class)
@NavEdge(to = TransactionKey::class, label = "операция")
@NavEdge(to = AnalysisKey::class, label = "анализ")
@Composable
fun HistoryScreen(...)

@NavPreview(route = HistoryKey::class, primary = true)
@Preview(showBackground = true, backgroundColor = 0xFFFFFFFF)
@Composable
fun HistoryScreenPreview() { ... }
```

`RootNavDisplay` owns root transitions and sets `from` explicitly.

```kotlin
// app/.../RootNavDisplay.kt
@NavEdge(from = SplashKey::class, to = AuthKey::class, label = "нет сессии")
@NavEdge(from = SplashKey::class, to = MainKey::class, label = "есть сессия")
@NavEdge(from = AuthKey::class, to = MainKey::class, label = "вход выполнен")
@Composable
fun RootNavDisplay(...)
```

### Current graph

The documented snapshot has **21 nodes, 22 edges and 17 modules**, with a thumbnail for every node. Layoutlib renders screens without an emulator.

![Finance Manager navigation](graphs/nav_graph/nav-graph.png)

The [interactive map](graphs/nav_graph/nav-graph.html) embeds thumbnails as base64 and supports clickable nodes. The [preview gallery](graphs/nav_graph/preview-gallery.html) groups every `@Preview` by module and package. [Static gallery](graphs/nav_graph/preview-gallery.png).

`./gradlew :app:exportNavGraphToDocs` updates the PNG and HTML versions of both files under `docs/graphs/nav_graph/`. See [commands](#commands).

The same transitions in text form:

```mermaid
flowchart TD
    Splash["SplashKey ★"]
    Auth[AuthKey]
    Main[MainKey]

    Splash -->|no session| Auth
    Splash -->|active session| Main
    Auth -->|signed in| Main

    Main -->|Expenses / Income tab| Today["TransactionsTodayKey<br/>isIncome"]
    Main -->|Accounts tab| MyAccounts[MyAccountsKey]
    Main -->|Categories tab| Category[CategoryKey]
    Main -->|Settings tab| Settings[SettingsKey]

    Today -->|history| History["HistoryKey<br/>isIncome"]
    Today -->|new / existing transaction| Transaction["TransactionKey<br/>isIncome, transactionId"]
    History -->|transaction| Transaction
    History -->|analysis| Analysis["AnalysisKey<br/>isIncome"]
    MyAccounts -->|create / edit account| Account["AccountKey<br/>accountId"]

    Settings -->|about| About[AboutTheProgramKey]
    Settings -->|security| Security[SecurityKey]
    Settings -->|appearance| Design[DesignAppKey]
    Settings -->|haptics| Haptics[HapticsKey]
    Settings -->|sounds| Sounds[SoundsKey]
    Settings -->|language| Languages[LanguagesKey]
    Settings -->|sync| Sync[SynchronizationKey]
    Settings -->|profile| Profile[ProfileKey]

    Security -->|set PIN| CreatePin[CreatePinKey]
    Profile -->|switch account| ProfileAuth[ProfileAuthKey]
```

`SettingsKey` is the sole entry to eight settings screens. Two paths reach `TransactionKey`. The bottom navigation tabs form four independent subtrees under `MainKey`.

- `MainKey` is a shell. `MainScreenPreview` renders the bottom bar and selected tab (“Expenses”) because the actual graph requires DI. The separate content nodes are `TransactionsTodayKey`, `MyAccountsKey`, `CategoryKey` and `SettingsKey`.
- Expenses and Income share `TransactionsTodayScreen` and `TransactionsTodayKey`. `isIncome=false` selects Expenses and `isIncome=true` selects Income. The plugin represents a parameterized route as one node, reflected in `MainKey → TransactionsTodayKey`. `HistoryKey`, `AnalysisKey` and `TransactionKey` also use `isIncome`.

## Previews and thumbnails

Layoutlib renders `@Preview` with `@NavPreview(route = XKey::class)` headlessly. Use `XContent(uiState = mock..., ...)` because `XScreen()` invokes `hiltViewModel()` without an available Hilt graph.

- `ProfileScreen` and `CreatePinScreen` needed new previews showing signed-in `ProfileContent` and PIN entry.
- `ProfileAuthKey` uses `@NavPreview(route = ProfileAuthKey::class)` on a preview of `AuthContent`.
- `PinEntryCommonScreen` takes `android.hardware.biometrics.BiometricPrompt.AuthenticationCallback`, unavailable in headless Layoutlib (`NoClassDefFoundError`). Compose the preview directly from `PinCodeScreenHeader`, `RoundedBoxesRow` and `Keyboard`.
- `PreviewPinLockScreen` lives in `PinLockScreenPreview.kt`. Kotlin compiles top-level functions in one file into one class. `ComposableInvoker` resolves all method parameter types with `getDeclaredMethods()`, so even an unused `BiometricPrompt` reference in `PinLockScreenContent` can break the preview. Move the preview to a file without the unavailable type.

| Screen | Visible | Layoutlib limitation |
|---|---|---|
| `SplashKey` | Blank background | `LottieAnimation` does not play |
| `AnalysisKey` | Period, amount and legend | YCharts `PieChart` uses a custom `Canvas` that does not render |

`AnalysisScreen` uses `mockTransactionUiStateSuccess` so the thumbnail shows the layout instead of the error state.

## Commands

The plugin registers tasks in every participating module. `:app` uses the aggregate graph.

| Command | Purpose |
|---|---|
| `./gradlew :app:aggregateNavGraph` | Merge all modules into `app/build/navgraph-aggregated/nav-graph.json` |
| `./gradlew :app:generateNavGraph` | Single module graph and previews in `app/build/navgraph/` |
| `./gradlew :app:exportNavGraphHtml` | Interactive HTML in `app/build/navgraph/` |
| `./gradlew :app:exportNavGraphImage` | PNG in `app/build/navgraph/` |
| **`./gradlew :app:exportNavGraphToDocs`** | Export map and gallery to `docs/graphs/nav_graph/` for commit via `app/build.gradle.kts` |
| `./gradlew :app:generatePreviewGallery` | Render all previews for the IDE |
| `./gradlew :app:exportPreviewGalleryHtml` | HTML gallery in `app/build/navgallery/` |
| `./gradlew :app:exportPreviewGalleryImage` | PNG gallery in `app/build/navgallery/` |
| `./gradlew navDump` | Rewrite `.nav` baselines across modules |
| `./gradlew navCheck` | Check against baselines in CI `nav-graph` |

Update the committed files after a graph change.

```bash
./gradlew :app:exportNavGraphToDocs
```

### Baseline `.nav`

Each annotated module has a committed `<module>/nav/*.nav` snapshot, similar to `apiDump` and `apiCheck`.

```
# feature/settings/impl/nav/impl.nav
dest SettingsKey
dest SecurityKey
...
edge SettingsKey -> SecurityKey  "безопасность"
```

A new transition adds an `edge` line to the PR. Run `./gradlew navDump` for intentional changes and commit the generated file. `navCheck` fails on differences (`failOnNavChange = true`) and missing baselines.

`navCheck` runs outside `check` as the first step of [nav-graph](../.github/workflows/ci.yml). Differences appear in Step Summary. `nav-graph-report` still uploads. See [CI](./ci-cd.md#how-individual-jobs-work). Only KSP is required, so Layoutlib failures cannot affect the check.

## Project configuration

- `soft.divan.feature.impl` and `soft.divan.android.app` call `Project.configureNavGraph()` from `build-logic/.../soft/divan/financemanager/NavGraph.kt`.
- `libs.versions.toml` sets `navgraph = "0.2.1"`. Root `build.gradle.kts` declares the plugin with `apply false`.
- `:api` contains keys but no annotated functions. The processor reads key arguments from the classpath.

### Settings and implications

```kotlin
extensions.configure<NavGraphExtension> {
    renderBackend.set(RenderBackend.LAYOUTLIB)
    galleryRenderBackend.set(RenderBackend.LAYOUTLIB)
}
```

The default `AUTO` generates `NavGraphRobolectricRenderTest` in every module. This would render previews in `testDebugUnitTest` and fail the unit test job. Layoutlib avoids that.

The plugin requires `testOptions.unitTests.isIncludeAndroidResources` for `apk_for_local_test`. Without it `resourceApkPath` is empty and rendering raises `FileNotFoundException`.

| Task | Cause | Fix |
|---|---|---|
| `:feature:auth:impl:processDebugUnitTestManifest` | AGP merges the Yandex ID SDK manifest with `${YANDEX_CLIENT_ID}` | Stub placeholders in `feature/auth/impl/build.gradle.kts`. `:app` supplies actual values. |
| `:feature:synchronization:impl:processDebugUnitTestResources` | `ic_sync_notification.xml` uses `?attr/colorControlNormal`, previously supplied through `:app` | Declare appcompat in `:sync` |
| `:feature:splash-screen:impl:testDebugUnitTest` | Task no longer `NO-SOURCE` and Gradle 9 fails `failOnNoDiscoveredTests` | Disable only for modules without `src/test` in `configureNavGraph` |

## Annotating a new screen

1. Register in `<Name>FeatureImpl.registerEntries`.
2. Add `@NavDestination(route = XKey::class)` to the screen's `@Composable`.
3. Repeat `@NavEdge(to = ..., label = "...")` per transition with Russian labels matching the UI.
4. Mark the primary preview with `@NavPreview(route = XKey::class, primary = true)`. Additional previews need no `primary`. `AuthScreen` has five states. Use DI-free `XContent(mock)`.
5. Run `./gradlew navDump` and commit `.nav` for `navCheck`.
6. Run `./gradlew :app:exportNavGraphToDocs` and commit the map and gallery.

A key without `@NavDestination` can appear as an empty card.

## Limitations

- One `@NavDestination` per screen. `AuthScreen` uses `AuthKey`, with a separate `@NavPreview` for `ProfileAuthKey`.
- Lottie, YCharts Canvas and `android.hardware.*` have headless limitations. Use simple DI-free previews.
- One process renders a module. If a preview times out, the remaining previews may show “no preview”, particularly on slow CI runners. Retry `exportPreviewGalleryImage` or `exportPreviewGalleryHtml`.
- The static graph shows both edges of `if (authStatus == UNAUTHORIZED)` without the condition. Unannotated edges are absent. Maintain annotations and run `navCheck`.
- The initial render downloads approximately 100 MB of `layoutlib` and `compose-preview-renderer`. Layoutlib 16.2.1 `Bridge` requires JDK 21 (class file 65). JDK 17 produces `UnsupportedClassVersionError` and missing previews while KSP can still generate the graph. See [CI](./ci-cd.md).
- Plugin 0.2.1 (July 2026) adds no tasks to `assembleDebug`, `check` or `testDebugUnitTest`.

## Key files

| File | Role |
|---|---|
| `build-logic/.../soft/divan/financemanager/NavGraph.kt` | Plugin configuration |
| `build-logic/.../FeatureImplConventionPlugin.kt` | Feature implementation plugin |
| `build-logic/.../AndroidAppConventionPlugin.kt` | App aggregation |
| `app/build.gradle.kts` | Export to docs |
| `docs/graphs/nav_graph/nav-graph.{png,html}` | Committed map |
| `docs/graphs/nav_graph/preview-gallery.{png,html}` | Committed gallery |
| `gradle/libs.versions.toml` | Version and artifact |
| `feature/*/impl/.../*Screen.kt` | Screen annotations |
| `app/.../presenter/navigation/RootNavDisplay.kt` | Root edges |
| `app/.../presenter/screens/MainScreen.kt` | MainKey and tabs |
| `*/nav/*.nav` | Baselines |
| `.github/workflows/ci.yml`, `nav-graph` job | CI check and report |
| `.github/actions/nav-graph/` | CI rendering and summary |
| `app/build/navgraph-aggregated/nav-graph.json` | Generated aggregate graph |
