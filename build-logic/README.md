# Build Logic (Convention Plugins)

**English** · [Русский](README.ru.md)

Gradle convention plugins in `build-logic` centralize Android, Kotlin and JVM settings, reduce duplication in `build.gradle.kts`, standardize module architecture and simplify project growth. They use Gradle Version Catalog, Kotlin DSL and convention over configuration.

## Module structure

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

## Shared utilities

### `Const`

All Android plugins use `NAMESPACE`, `COMPILE_SDK`, `MIN_SDK`, `JAVA_VERSION` and `VERSION_CODE / VERSION_NAME`.

### `Conf`

Use names for `implementation`, `debugImplementation`, `testImplementation`, `api` and `ksp` instead of repeating string literals.

### Version Catalog helpers

Access `libs.versions.toml` through `Project.libs`, `Project.lib(alias)`, `Project.bundle(alias)`, `Project.version(alias)` and `Project.applyPlugin(alias)`.

### Namespace generation

```kotlin
fun generateNamespace(project: Project): String
```

Generate the namespace from `project.path` without setting `namespace` manually in each module.

```
:feature:auth → soft.divan.financemanager.feature.auth
```

## Android base configuration

### `configureBaseAndroid()`

All Android convention plugins use this shared configuration for application and library modules. It sets `compileSdk`, `minSdk`, `namespace`, the `release` build type with ProGuard and Java/Kotlin compatibility.

## Compose dependencies

### `addDefaultComposeDependencies()`

Adds Compose BOM, `ui-tooling-preview`, `material3` and `hilt-navigation-compose` to `app` and `feature:impl`.

## Test dependencies

### `addDefaultUnitTestDependencies()`

Adds the `unit-test` bundle from `libs.versions.toml` to `testImplementation`. It includes `junit`, `mockk`, `assertj-core` and `kotlinx-coroutines-test`.

`soft-divan-jvm-library`, `soft-divan-core` and `soft-divan-feature-impl` apply it automatically. Declare module-specific dependencies such as `robolectric` and `androidTestImplementation` in the module.

## Convention plugins

### `soft-divan-android-base`

Applies `kotlin-android`, `ktlint`, shared Kotlin compiler options and custom lint checks (`:lint`) to Android modules.

### `soft-divan-android-app`

Applies Android application, Compose, Kotlin serialization for root navigation keys, Hilt, Firebase, navgraph (`configureNavGraph()`), the graph plugin and build time tracker. Configures versionCode, versionName, targetSdk, Compose and default Compose dependencies.

### `soft-divan-firebase`

Adds Firebase BOM and Crashlytics. `AndroidAppFirebaseConventionPlugin` applies Google Services and Crashlytics by default and with `-PofflineDemo=false`. Only the exact value `-PofflineDemo=true` disables both. This skips processing local Firebase configuration. Firebase BOM and Crashlytics remain on the application classpath for shared code.

Run `./gradlew -p build-logic :convention:test --tests FirebaseConventionFunctionalTest` from the repository root. TestKit checks the plugins with no property and with `false`, `true` and `TRUE`.

Crashlytics is disabled in `debug` and enabled in `release`.

### `soft-divan-core`

Applies `android-library`, `soft-divan-android-base` and the unit-test bundle via `addDefaultUnitTestDependencies()`. Excludes Compose and DI.

### `soft-divan-feature-api`

For contracts, interfaces, public models and navigation keys (`NavKey`). Applies `kotlin-serialization` and adds `kotlinx-serialization-core`. Navigation 3 restores the back stack using `@Serializable` keys. Excludes Compose and implementations.

### `soft-divan-feature-impl`

Applies Android library, Compose, Hilt and navgraph (`configureNavGraph()`). Adds Compose dependencies, debug `ui-tooling` and the unit-test bundle via `addDefaultUnitTestDependencies()`.

### `configureNavGraph()`

This utility (`soft/divan/financemanager/NavGraph.kt`) is used by `soft-divan-feature-impl` and `soft-divan-android-app`. It applies `com.github.skydoves.navgraph`. KSP collects each module's screens from `@NavDestination`, `@NavEdge` and `@NavPreview`. `:app` aggregates all graphs.

It sets `renderBackend = LAYOUTLIB` to prevent generation of a Robolectric rendering test in `testDebugUnitTest`. It disables `failOnNoDiscoveredTests` in modules without `src/test` because `includeAndroidResources` prevents the empty task from being `NO-SOURCE`. See [navigation graph](../docs/nav-graph.md).

### `soft-divan-hilt`

Applies `hilt` and `ksp` and adds `hilt-android` and `hilt-compiler`.

### `soft-divan-jvm-library`

Applies `java-library`, `kotlin-jvm` and `ktlint` for pure JVM and domain modules. Adds `kotlinx-coroutines-core`, `javax.inject` and the unit-test bundle via `addDefaultUnitTestDependencies()`.

### `soft-divan-build-time-tracker`

Generates CSV reports sorted by duration for tasks taking at least one second in `build/reports/buildTimeTracker`.

## Project integration

In the root `settings.gradle.kts`:

```kotlin
includeBuild("build-logic")
```

In a module:

```kotlin
plugins {
    alias(libs.plugins.soft.divan.feature.impl)
}
```

## Building build-logic

- ktlint uses the same CLI as the main project (`libs.versions.ktlintCli`). Without an explicit version it defaulted to 1.5.0.
- `kotlin-dsl` brings the KGP bundled with Gradle. The buildscript raises it to `libs.versions.kotlin` (GHSA-r937-wjx7-w2jp). This produces an `Unsupported Kotlin plugin version` warning during configuration. `security-constraints-ktlint` upgrades logback from ktlint-cli. See the [constraint inventory](../docs/dependency-vulnerabilities.md) for removal conditions.
