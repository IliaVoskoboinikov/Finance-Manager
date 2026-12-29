# `:app`

**English** · [Русский](README.ru.md)

## Responsibility

The application module assembles all other modules.

- `App` (`@HiltAndroidApp`) and `MainActivity` (`@AndroidEntryPoint`) are the entry points.
- `presenter/navigation/RootNavGraph.kt` and `BottomNavGraph.kt` build the root graph. Hilt injects each `FeatureApi` and the host calls `registerGraph(...)` so features need no direct screen dependencies.
- `di/` configures app-level DI (`AppModule` and feature graph assembly). Unhandled coroutine errors in `ApplicationScope` reach `ErrorLogger`. Release builds with Firebase send nonfatal events to Crashlytics with a fixed description, types and stacks of the cause chain, omitting raw messages and suppressed exceptions. Without Firebase only logcat receives them.
- `Theme.FinanceManager` uses DayNight and background colors from `values` and `values-night` in `colors.xml`. `MainActivity` waits for the theme mode, passes it to `UiModeManager.setApplicationNightMode` (API 31+, system splash) and styles system bars via `presenter/theme/ThemeModeExt.kt`.
- `App` reads database keys first (`InitializeLocalDataUseCase`). `MainActivity` builds the main screen only when data is open and sets `FLAG_SECURE` before the first frame. The PIN lock replaces the graph. `presenter/LocalDataHost` retains state (`rememberSaveableStateHolder`) and ViewModels (`MainGraphViewModel`) until unlock. Wiping data while hidden changes `ObserveLocalDataGenerationUseCase` and resets the graph session. `lifecycle/LocalDataAutoLock` closes a PIN-level database after five minutes in the background. See [encryption](../docs/encryption.md).
- `res/xml/data_extraction_rules.xml` and `backup_rules.xml` exclude all data from backups and device transfers.
- The build configures signing and Yandex OAuth placeholders (`YANDEX_CLIENT_ID` from `local.properties` or CI, see `:feature:auth:impl`).
- `proguard-rules.pro` contains R8 keep rules for Gson DTOs and Navigation 3 keys and `-dontwarn` for missing classes such as `kotlinx.parcelize` in Yandex ID SDK.

`:app` depends on all `:core:*`, `:feature:*:api` and `:feature:*:impl` modules and `:sync`. Run `./gradlew :app:assertModuleGraph` to check the graph.

## Module dependency graph

A simplified diagram.

```mermaid

graph TB
    subgraph Core
        direction TB
        common[common]:::library
        database[database]:::library
        data[data]:::library
        domain[domain]:::library
        network[network]:::library
        uikit[uikit]:::library
        auth[auth]:::library
        logging_error[logging-error]:::library
        core_feature_api[core:feature-api]:::library
    end

    subgraph Features
        direction TB
        feature_api[feature:<name>:api]:::feature
        feature_impl[feature:<name>:impl]:::feature
    end

    app[app]:::app
    sync[sync]:::library

%% App depends on Core
    app --> common
    app --> database
    app --> data
    app --> domain
    app --> network
    app --> uikit
    app --> auth
    app --> logging_error
    app --> sync

%% App depends on Features
    app --> feature_api
    app --> feature_impl

%% Feature pattern
    feature_api --> core_feature_api
    feature_impl --> feature_api
    feature_impl --> data
    feature_impl --> domain
    feature_impl --> network
    feature_impl --> uikit

%% Core dependencies
    data --> common
    data --> database
    data --> network
    data --> domain
    data --> auth
    data --> logging_error


    classDef app fill:#CAFFBF,stroke:#000,stroke-width:2px,color:#000;
    classDef feature fill:#FFD6A5,stroke:#000,stroke-width:2px,color:#000;
    classDef library fill:#9BF6FF,stroke:#000,stroke-width:2px,color:#000;


```

## Offline demo

With JDK 21 and SDK 36 run `./gradlew -PofflineDemo=true :app:installDebug`.
**Finance Manager Demo** (Russian **Finance Manager Демо**) installs separately as `soft.divan.financemanager.demo`.
The manifest omits INTERNET and FirebaseInitProvider. The demo ignores local Firebase configuration.
The flag disables release builds. Remove it to install the normal app. Use only fictional data.

Select **Open demo**. On a clean install, check the Demo · USD account with a $5,700 balance and 90 transactions over 178 days.
In Settings open Profile and select **Reset demo**. Android stops the process and clears only the demo package, including settings. Relaunch for fresh data.
On a clean emulator verify entry and navigation to accounts with `./gradlew -PofflineDemo=true :app:connectedDebugAndroidTest`.

### Local beta

```sh
./gradlew -PofflineDemo=true -PversionCode=3000 -PversionName=0.3.0-beta.1 :app:assembleBeta
```

The build produces `app/build/outputs/apk/beta/app-beta.apk` with R8, debugging disabled
and a local debug signature. Use it for device testing. Public release is disabled.
The demo ignores API_TOKEN and YANDEX_CLIENT_ID even when configured locally.

Debug and beta share the demo package. With matching signing keys, upgrading from a
lower version code preserves records, including older RUB and EUR accounts. Android
may reject an older debug build over beta. The regular app installs separately.

**Limitation.** Totals add different currencies without conversion. For example, 53 ₽,
$53 and €53 incorrectly total 159 ₽. Verify totals using a single currency.
Copy any records you need before resetting. Reset permanently clears both demo builds.
