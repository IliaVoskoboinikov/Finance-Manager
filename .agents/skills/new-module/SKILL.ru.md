# Создание модуля

[English](SKILL.md) · **Русский**

Используй `docs/agents/module-rules.md`. Повтори структуру соседнего модуля, например `feature/account` или `core/*`.

## 1. Уточни недостающие данные

- Тип — `feature` (`:api` и `:impl`) или `core` (одна библиотека).
- Имя каталога в kebab-case, например `budget` или `my-goals`. В пакете Kotlin убери дефисы, например `soft.divan.financemanager.feature.mygoals`.
- Для фичи уточни, есть ли экран с переходом через `FeatureApi`.

## 2. Структура фичи

Подставь имя каталога вместо `<name>` и имя пакета без дефисов вместо `<pkg>`.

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

**`<Name>Key.kt`** — публичный контракт навигации Navigation 3. Аргументы экрана передавай в полях ключа.
```kotlin
package soft.divan.financemanager.feature.<pkg>.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/** KDoc: что за экран. */
@Serializable
data object <Name>Key : NavKey     // или data class <Name>Key(val id: String) : NavKey
```
`@Serializable` обязателен для восстановления стека после смерти процесса.

**impl/build.gradle.kts** — добавь только используемые зависимости `core:*` и `:api` других фич.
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
Типобезопасный accessor для `my-goals` — `projects.feature.myGoals.api`.

**`<Name>FeatureImpl.kt`** реализует `<Name>FeatureApi`, использует `@Inject constructor()` и
`registerEntries(scope, navigator, modifier) { scope.entry<<Name>Key> { ... } }`
(см. `feature/account/impl/.../navigation/AccountFeatureImpl.kt`).
Регистрируй только свои ключи. Для перехода используй `navigator.goTo(OtherKey)`, для возврата — `navigator.back(from = key)` из `scope.entry<<Name>Key> { key -> … }`. Регистрируй ключ один раз.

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

Для экрана в графе приложения добавь привязку в `app/.../di/FeatureNavigationModule.kt`.
```kotlin
    @Binds
    @IntoSet
    fun bind<Name>Feature(impl: <Name>FeatureApi): FeatureApi
```
Без неё экран не попадёт в `entryProvider` и переход упадёт во время выполнения. Вкладку нижней навигации добавь также в `app/.../presenter/navigation/ScreenBottom.kt`.

## 3. Структура core

```
core/<name>/build.gradle.kts        # plugins { alias(libs.plugins.soft.divan.core) }
core/<name>/README.md
core/<name>/src/main/AndroidManifest.xml
core/<name>/src/main/java/soft/divan/financemanager/core/<pkg>/...
```
Модули `core:*` не должны зависеть от `feature:*` и `app`.

## 4. Регистрация

Уточни потребителя. Подключи оба модуля фичи в `app/build.gradle.kts` по примеру account. Библиотеку подключи только к её потребителю. Проверь достижимость и метрики по `docs/aalekh.md`.

В `settings.gradle.kts` добавь модули рядом с аналогичными.
```kotlin
include(":feature:<name>:api")
include(":feature:<name>:impl")
// For a core library instead: include(":core:<name>")
```

## 5. Документация модуля

Создай README.md на английском и README.ru.md на русском с взаимными ссылками. Минимальный русский вариант.
```markdown
# `:feature:<name>:api`

[English](README.md) · **Русский**

## Назначение

<назначение модуля в одну строку>

## Граф зависимостей модуля

<!--region graph-->
<!--endregion-->
```
Сохраняй маркеры графа для генератора.

## 6. Проверка

```bash
./gradlew :app:assertModuleGraph aalekhCheck navCheck
./gradlew :feature:<name>:impl:check   # or :core:<name>:check
./gradlew ktlintCheck detekt
```
При намеренном изменении графа проверь diff перед обновлением бейзлайнов по module-rules.md. Исправь нарушения графа и стиля. Укажи созданные модули и их место в графе.
