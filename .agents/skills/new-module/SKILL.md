---
name: new-module
description: Scaffold a new Gradle module in Finance-Manager following the project's module-rules — a feature (:api + :impl with FeatureApi wiring) or a core:* library. Use when the user asks to create/add a new module, feature, or core library.
---

**English** · [Русский](SKILL.ru.md)

# Scaffold a new module

Create a new module that conforms to `docs/agents/module-rules.md`. Never invent an
ad-hoc structure — mirror an existing sibling (`feature/account` for features,
any `core/*` for libraries).

## 1. Clarify inputs (ask only if missing)

- **Type:** `feature` (split into `:api` + `:impl`) or `core` (single library).
- **Name:** kebab-case for the directory (e.g. `budget`, `my-goals`). The Kotlin
  package strips dashes: `my-goals` → `soft.divan.financemanager.feature.mygoals`.
- For a feature: does it have a navigable screen (needs `FeatureApi` route wiring)?

## 2. Feature module layout

Dirs (replace `<name>` = kebab dir, `<pkg>` = dash-stripped package segment):

```
feature/<name>/api/build.gradle.kts
feature/<name>/api/README.md
feature/<name>/api/src/main/AndroidManifest.xml            (empty <manifest></manifest>)
feature/<name>/api/src/main/java/soft/divan/financemanager/feature/<pkg>/api/<Name>FeatureApi.kt
feature/<name>/api/src/main/java/soft/divan/financemanager/feature/<pkg>/api/<Name>Key.kt
feature/<name>/impl/build.gradle.kts
feature/<name>/impl/README.md
feature/<name>/impl/src/main/AndroidManifest.xml
feature/<name>/impl/src/main/java/soft/divan/financemanager/feature/<pkg>/impl/navigation/<Name>FeatureImpl.kt
feature/<name>/impl/src/main/java/soft/divan/financemanager/feature/<pkg>/impl/di/<Name>BinderModule.kt
```

**api/build.gradle.kts**
```kotlin
plugins {
    alias(libs.plugins.soft.divan.feature.api)
}

dependencies {
    api(projects.core.featureApi)
}
```

**`<Name>FeatureApi.kt`**
```kotlin
package soft.divan.financemanager.feature.<pkg>.api

import soft.divan.financemanager.core.featureapi.FeatureApi

interface <Name>FeatureApi : FeatureApi
```

**`<Name>Key.kt`** — the feature's public navigation contract (Navigation 3). Pass screen arguments as key fields instead of route strings:
```kotlin
package soft.divan.financemanager.feature.<pkg>.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/** KDoc: что за экран. */
@Serializable
data object <Name>Key : NavKey     // или data class <Name>Key(val id: String) : NavKey
```
`@Serializable` is required to restore the back stack after process death.

**impl/build.gradle.kts** (add only the `core:*` / other-feature `:api` deps actually used)
```kotlin
plugins {
    alias(libs.plugins.soft.divan.feature.impl)
}

dependencies {
    implementation(projects.feature.<accessor>.api)
    implementation(projects.core.domain)
    implementation(projects.core.uikit)
}
```
Note: type-safe accessors camel-case dashes — `my-goals` → `projects.feature.myGoals.api`.

**`<Name>FeatureImpl.kt`** — implements `<Name>FeatureApi`, `@Inject constructor()`, and
`registerEntries(scope, navigator, modifier) { scope.entry<<Name>Key> { ... } }`
(see `feature/account/impl/.../navigation/AccountFeatureImpl.kt`).
Register only your own keys. Navigate to another feature with `navigator.goTo(OtherKey)`,
return with `navigator.back(from = key)` from `scope.entry<<Name>Key> { key -> … }`. Register each key only once.

**`<Name>BinderModule.kt`**
```kotlin
package soft.divan.financemanager.feature.<pkg>.impl.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import soft.divan.financemanager.feature.<pkg>.api.<Name>FeatureApi
import soft.divan.financemanager.feature.<pkg>.impl.navigation.<Name>FeatureImpl

@Module
@InstallIn(SingletonComponent::class)
interface <Name>BinderModule {
    @Binds
    fun bind<Name>Router(impl: <Name>FeatureImpl): <Name>FeatureApi
}
```

If the feature owns a screen wired into the app graph, add a binding to
`app/.../di/FeatureNavigationModule.kt`:
```kotlin
    @Binds
    @IntoSet
    fun bind<Name>Feature(impl: <Name>FeatureApi): FeatureApi
```
Without this binding the screens are absent from `entryProvider` and navigation fails at runtime. Also register a bottom navigation tab in
`app/.../presenter/navigation/ScreenBottom.kt`.

## 3. Core module layout

```
core/<name>/build.gradle.kts        # plugins { alias(libs.plugins.soft.divan.core) }
core/<name>/README.md
core/<name>/src/main/AndroidManifest.xml
core/<name>/src/main/java/soft/divan/financemanager/core/<pkg>/...
```
Remember the dependency rule: `core:*` must NEVER depend on `feature:*` or `app`.

## 4. Register the module

Before registering a module, confirm the consumer. Wire both feature modules into
`app/build.gradle.kts` (see account). For a library, add the dependency only to its
actual consumer. Check reachability and architecture metrics in `docs/aalekh.md`.

Add the include(s) to `settings.gradle.kts`, grouped with siblings:
```kotlin
include(":feature:<name>:api")
include(":feature:<name>:impl")
// For a core library instead: include(":core:<name>")
```

## 5. Module documentation

Create README.md in English and README.ru.md in Russian, with reciprocal links. Minimum English structure:
```markdown
# `:feature:<name>:api`

**English** · [Русский](README.ru.md)

## Responsibility

<one line: what this module is for>

## Module dependency graph

<!--region graph-->
<!--endregion-->
```
The graph block is regenerated by tooling — leave the markers.

## 6. Verify

```bash
./gradlew :app:assertModuleGraph aalekhCheck navCheck
./gradlew :feature:<name>:impl:check   # or :core:<name>:check
./gradlew ktlintCheck detekt
```
For intentional graph changes inspect the diff before refreshing baselines per module-rules.md.
Fix any graph or style violations before reporting done. Report which module(s)
were created and their place in the dependency graph.
