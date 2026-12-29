# Navigation 3

**English** · [Русский](navigation3.ru.md)

How Finance Manager uses `androidx.navigation3`. Start with the library, then explore the app's graph and practice adding screens.

1. [How Navigation 3 works](#part-i--how-navigation-3-works)
2. [Finance Manager navigation](#part-ii--finance-manager-navigation)
3. [Practice](#part-iii--practice)

> The [navigation graph guide](./nav-graph.md) explains how annotations generate the [screen map](graphs/nav_graph/nav-graph.png) and [interactive map](graphs/nav_graph/nav-graph.html).

---

## Part I — How Navigation 3 works

### 1. The back stack is a list

Navigation 2 (`androidx.navigation:navigation-compose`) owned the navigation state.

```kotlin
val navController = rememberNavController()      // Library-owned state
NavHost(navController, startDestination = "expenses") {
    composable("transaction/{id}/{isIncome}") { entry -> ... }
}
navController.navigate("transaction/42/false")   // Navigate by string
```

- String routes encoded arguments in URL-like paths. The caller parsed them with `navArgument`, `NavType` and `backStackEntry.arguments?.getBoolean(...)`.
- `NavController` hid the back stack. Removing a specific screen or keeping separate tab stacks required `popUpTo`, `saveState` and `restoreState`.
- The graph was a tree of `navigation(...)` blocks inside `NavHost`. Nesting had to match actual navigation.

In Navigation 3 the app owns a list.

```kotlin
val backStack = rememberNavBackStack(ExpensesKey)   // MutableList<NavKey>

backStack.add(TransactionKey(isIncome = false, transactionId = "42"))            // Forward
backStack.removeAt(backStack.lastIndex)             // Back
```

Without `NavController`, navigation is ordinary Kotlin list manipulation. `NavDisplay` renders the top entry. The app can insert a screen, combine stacks or show a list and its detail together.

### 2. Three building blocks

#### `NavKey` — screen identity

Use a serializable Kotlin class or object.

```kotlin
@Serializable
data object CategoryKey : NavKey                                  // Screen without arguments

@Serializable
data class TransactionKey(                                        // Screen with arguments
    val isIncome: Boolean,
    val transactionId: String? = null
) : NavKey
```

`NavKey` is a marker interface. Screen arguments are typed fields checked at compile time. No route strings are needed.

#### `entryProvider` — screen content

A DSL maps keys to content.

```kotlin
val provider = entryProvider {
    entry<CategoryKey> { CategoriesScreen() }

    entry<TransactionKey> { key ->                 // Typed key: TransactionKey
        TransactionScreen(
            isIncome = key.isIncome,
            transactionId = key.transactionId
        )
    }
}
```

`entryProvider` returns `(NavKey) -> NavEntry`. Each `NavEntry` combines the key, content and metadata such as an animation. Register each key exactly once. Duplicate `entry<X>` declarations fail. The registry is flat.

#### `NavDisplay` — rendering

```kotlin
NavDisplay(
    backStack = backStack,
    onBack = { backStack.removeAt(backStack.lastIndex) },
    entryDecorators = listOf(
        rememberSaveableStateHolderNavEntryDecorator(),
        rememberViewModelStoreNavEntryDecorator()
    ),
    entryProvider = provider
)
```

`NavDisplay` renders the supplied list without owning it. It animates transitions between top entries and handles system back, including predictive back.

### 3. What happens on each frame

```mermaid
sequenceDiagram
    participant UI as Screen
    participant BS as backStack (List<NavKey>)
    participant ND as NavDisplay
    participant EP as entryProvider

    UI->>BS: add(TransactionKey(...))
    Note over BS: snapshot state changed
    BS-->>ND: recomposition
    ND->>EP: entryProvider(top key)
    EP-->>ND: NavEntry(content = @Composable)
    ND->>ND: animate old → new
    ND->>UI: NavEntry.Content()
```

System back calls `onBack`, which drops the last element. `NavDisplay` recomposes and displays the previous key.

### 4. Decorators for ViewModel and `rememberSaveable`

Navigation 2 used `NavBackStackEntry` as `ViewModelStoreOwner` and `SavedStateRegistryOwner`. In Navigation 3 decorators add these capabilities to `NavEntry`.

| Decorator | Purpose |
|---|---|
| `rememberSaveableStateHolderNavEntryDecorator()` | Keeps `rememberSaveable` state while the screen is deeper in the stack and across process death. |
| `rememberViewModelStoreNavEntryDecorator()` | Provides a `ViewModelStore` and `SavedStateRegistry` per entry. `hiltViewModel()` and `viewModel()` work as before. Removing the entry clears its ViewModel. |

`NavDisplay` wraps each entry in decorators using `CompositionLocalProvider`. The decorator supplies `LocalViewModelStoreOwner` implementing `HasDefaultViewModelProviderFactory`. `rememberViewModelStoreNavEntryDecorator` comes from `androidx.lifecycle:lifecycle-viewmodel-navigation3`.

### 5. Saving and serialization

`rememberNavBackStack(...)` wraps a list in `rememberSaveable`. Use `@Serializable` keys so kotlinx.serialization can save type and fields. Restoration loads the class by name (`NavKeySerializer` → `Class.forName` → generated serializer).

- A missing `@Serializable` fails at state saving rather than navigation. Check it in review and tests.
- R8 needs keep rules for key classes. See `app/proguard-rules.pro`.
- Use IDs and primitive fields. Exclude lambdas, `Context` and entire domain models.

### 6. Back and predictive back

`NavDisplay` calls `onBack` only when more than one entry remains. With one entry the system handles back and minimizes the app. Keep the stack nonempty. Predictive back on Android 14+ previews the previous screen through `predictivePopTransitionSpec`.

### 7. Scenes with multiple screens

`SceneStrategy` can group the top N keys into one scene, such as a tablet list and detail or a dialog over a screen. `SinglePaneSceneStrategy` is the default. Finance Manager uses single-pane layouts.

### 8. Correspondence table

| Navigation 2 | Navigation 3 |
|---|---|
| `NavController` | App-owned `NavBackStack` (`MutableList<NavKey>`) |
| `NavHost` | `NavDisplay` |
| `composable("route/{id}")` | `entry<Key> { key -> }` |
| String route + `navArgument` | Fields on a `data class` key |
| `navigate("route")` | `backStack.add(Key)` |
| `popBackStack()` | `backStack.removeAt(lastIndex)` |
| `popUpTo(0) { inclusive = true }` | `backStack.clear(); backStack.add(Key)` |
| Nested graphs `navigation(...)` | Flat `entryProvider` and stack composition in code |
| `NavBackStackEntry` as ViewModel owner | `entryDecorators` |
| `saveState`/`restoreState` for tabs | A separate list per tab |
| Built-in deep links | Manual `Intent` → keys → stack |

---

## Part II — Finance Manager navigation

### 1. Overview

```mermaid
graph TB
    MA["MainActivity<br/>setContent"] --> RND["RootNavDisplay<br/>root back stack"]
    RND --> SPL["SplashKey"]
    RND --> AUTH["AuthKey"]
    RND --> MAIN["MainKey"]
    MAIN --> MS["MainScreen<br/>bottom navigation"]
    MS --> TLB["TopLevelBackStack<br/>5 tab stacks"]
    MS --> MND["MainNavDisplay<br/>all features"]
    TLB --> MND
    FEAT["Set&lt;FeatureApi&gt;<br/>15 features"] --> MND
```

Two `NavDisplay` instances operate independently. The root displays startup, authentication or the main shell. The main display renders content inside the shell with bottom navigation.

### 2. Feature contract

`:core:feature-api` contains two interfaces and an extension.

```kotlin
interface FeatureApi {
    fun registerEntries(
        scope: EntryProviderScope<NavKey>,   // Register feature screens here
        navigator: Navigator,                // Navigate to other screens
        modifier: Modifier = Modifier
    )
}

interface Navigator {
    fun goTo(key: NavKey)        // Open or return to an existing key
    fun back(from: NavKey)       // Close from only if it is on top
}

fun EntryProviderScope<NavKey>.register(featureApi: FeatureApi, navigator: Navigator, modifier: Modifier = Modifier)
```

`Navigator` hides the five stacks from each feature. `TopLevelBackStack` implements it and adds screens to the selected tab.

Both operations are idempotent. `MainNavDisplay` disables animations, so the second tap can reach a new screen within one frame.

- `goTo` returns to an existing key and removes screens above it. At the top it does nothing. This prevents duplicate `contentKey` values sharing `ViewModelStore` and saved state, requiring two back presses. It also handles A → B → A.
- `back(from = key)` closes only the calling screen. A second tap on ✕ or a late `Saved` event cannot close the screen underneath. The host alone handles system `back()`.

ViewModels prevent duplicate writes from a double tap on ✓. See [repeated taps](agents/architecture.md#repeated-taps).

A complete feature example:

```kotlin
class HistoryFeatureImpl @Inject constructor() : HistoryFeatureApi {

    override fun registerEntries(
        scope: EntryProviderScope<NavKey>,
        navigator: Navigator,
        modifier: Modifier
    ) {
        scope.entry<HistoryKey> { historyKey ->
            val isIncome = historyKey.isIncome

            HistoryScreen(
                modifier = modifier,
                isIncome = isIncome,
                onNavigateBack = { navigator.back(from = historyKey) },
                onNavigateToTransaction = { id ->
                    navigator.goTo(TransactionKey(isIncome = isIncome, transactionId = id))
                },
                onNavigateToAnalysis = { navigator.goTo(AnalysisKey(isIncome = isIncome)) }
            )
        }
    }
}
```

Register only the feature's own screens. To open another screen, use its key from `:api` without importing its `FeatureApi` or composable.

### 3. Application keys

| Key | Module | Arguments | Stack |
|---|---|---|---|
| `SplashKey` | `feature:splash-screen:api` | — | Root |
| `AuthKey` | `feature:auth:api` | — | Root |
| `MainKey` | `app` (internal) | — | Root |
| `TransactionsTodayKey` | `feature:transactions-today:api` | `isIncome` | Expenses / Income |
| `HistoryKey` | `feature:history:api` | `isIncome` | Tab stack |
| `AnalysisKey` | `feature:analysis:api` | `isIncome` | Tab stack |
| `TransactionKey` | `feature:transaction:api` | `isIncome`, `transactionId?` | Tab stack |
| `MyAccountsKey` | `feature:my-accounts:api` | — | Accounts |
| `AccountKey` | `feature:account:api` | `accountId?` | Tab stack |
| `CategoryKey` | `feature:category:api` | — | Categories |
| `SettingsKey` | `feature:settings:api` | — | Settings |
| `AboutTheProgramKey` | `feature:settings:api` | — | Tab stack |
| `SecurityKey`, `CreatePinKey` | `feature:security:api` | — | Tab stack |
| `DesignAppKey` | `feature:design-app:api` | — | Tab stack |
| `HapticsKey` | `feature:haptics:api` | — | Tab stack |
| `SoundsKey` | `feature:sounds:api` | — | Tab stack |
| `LanguagesKey` | `feature:languages:api` | — | Tab stack |
| `SynchronizationKey` | `feature:synchronization:api` | — | Tab stack |
| `ProfileKey`, `ProfileAuthKey` | `feature:auth:api` | — | Settings tab |

`AuthKey` handles initial sign-in in the root stack without bottom navigation. Success replaces the stack with `MainKey`. `ProfileAuthKey` handles sign-in from Profile within Settings. Success calls `back(from = ProfileAuthKey)`. The two types replace `auth-screen` and `settings/profile-screen/auth-screen`.

### 4. Assembling `Set<FeatureApi>`

`TransactionKey` is reachable from Today and History. Hilt multibinding registers the feature once.

```kotlin
// app/di/FeatureNavigationModule.kt
@Module
@InstallIn(SingletonComponent::class)
interface FeatureNavigationModule {
    @Binds @IntoSet fun bindTransactionsTodayFeature(impl: TransactionsTodayFeatureApi): FeatureApi
    @Binds @IntoSet fun bindTransactionFeature(impl: TransactionFeatureApi): FeatureApi
    // ... 15 features
}
```

```kotlin
// app/presenter/navigation/MainNavDisplay.kt
entryProvider = entryProvider<NavKey> {
    features.forEach { feature -> register(featureApi = feature, navigator = backStack) }
}
```

A binding adds the feature to the graph without edits to other features. Each feature owns its keys. Splash and root authentication register explicitly in `RootNavDisplay` because they use a separate stack and completion callbacks.

### 5. Root back stack

```kotlin
val backStack = rememberNavBackStack(SplashKey)

NavDisplay(backStack = backStack, onBack = { backStack.removeAt(backStack.lastIndex) }, ...) {
    splashFeatureApi.registerEntries(scope = this, onFinish = { /* → AuthKey or MainKey */ })
    authFeatureApi.registerRootEntries(scope = this, onAuthSuccess = { backStack.replaceAll(MainKey) })
    entry<MainKey> { mainScreen() }
}
```

Root transitions replace the entire stack, equivalent to `popUpTo(0) { inclusive = true }` in Navigation 2.

```kotlin
private fun NavBackStack<NavKey>.replaceAll(key: NavKey) {
    clear()
    add(key)
}
```

| Event | Action |
|---|---|
| Splash ends, unauthorized | `replaceAll(AuthKey)` |
| Splash ends, authorized | `replaceAll(MainKey)` |
| Login succeeds on `AuthKey` | `replaceAll(MainKey)` |
| `AuthStatus.UNAUTHORIZED` at any point | `replaceAll(AuthKey)` through `LaunchedEffect` |

### 6. Tab back stacks

`TopLevelBackStack` manages five independent stacks.

```kotlin
class TopLevelBackStack(
    private val tabKeys: List<NavKey>,                 // 5 tab roots
    private val tabStacks: List<NavBackStack<NavKey>>, // 5 stacks
    private val currentTabIndex: MutableIntState       // Selected tab
) : Navigator
```

`displayStack` determines the list passed to `NavDisplay`.

```kotlin
val displayStack: List<NavKey>
    get() = if (currentTabIndex.intValue == START_TAB_INDEX) {
        currentStack.toList()
    } else {
        listOf(tabKeys[START_TAB_INDEX]) + currentStack
    }
```

Outside the starting tab, the current stack sits above the Expenses root.

| Action | `displayStack` |
|---|---|
| Launch | `[Expenses]` |
| Expenses → History | `[Expenses, History(expenses)]` |
| Switch to Settings | `[Expenses, Settings]` |
| Settings → Security → PIN | `[Expenses, Settings, Security, PIN]` |
| Return to Expenses | `[Expenses, History(expenses)]` with the stack preserved |

Back behaves like `popUpTo(startDestination) { saveState = true }`.

```kotlin
fun back() {   // системный Back; фичи зовут back(from), который проверяет вершину и вызывает его
    when {
        currentStack.size > 1 -> currentStack.removeAt(currentStack.lastIndex)  // Back inside tab
        currentTabIndex.intValue != START_TAB_INDEX ->
            currentTabIndex.intValue = START_TAB_INDEX                          // Tab root → start tab
    }
    // At the start tab root NavDisplay does not call onBack.
    // System back minimizes the app.
}
```

`currentTabKey` selects the highlighted tab by stack root. History and Analysis therefore highlight the originating tab. Expenses and Income share a screen with distinct `TransactionsTodayKey(isIncome = false / true)` values and independent stacks.

### 7. Arguments and ViewModel

`NavEntry` carries no `Bundle`, so `SavedStateHandle` no longer contains navigation arguments. Screens read fields from keys and pass them to Hilt assisted factories.

```kotlin
@HiltViewModel(assistedFactory = HistoryViewModel.Factory::class)
class HistoryViewModel @AssistedInject constructor(
    private val getTransactionsByPeriodUseCase: GetTransactionsByPeriodUseCase,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @Assisted private val isIncome: Boolean
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(isIncome: Boolean): HistoryViewModel
    }
}
```

```kotlin
@Composable
fun HistoryScreen(
    isIncome: Boolean,
    ...
    viewModel: HistoryViewModel =
        hiltViewModel<HistoryViewModel, HistoryViewModel.Factory> { factory ->
            factory.create(isIncome = isIncome)
        }
)
```

Transaction, History, Analysis and Account use this pattern. Constructor arguments are explicit and tests supply values directly. Screens without arguments still use `hiltViewModel()`.

### 8. State retention

| State | Mechanism |
|---|---|
| Root (`SplashKey`, `AuthKey`, `MainKey`) | `rememberNavBackStack` in `RootNavDisplay` |
| Tab stacks | `rememberNavBackStack` per tab in `rememberTopLevelBackStack` |
| Selected tab | `rememberSaveable { mutableIntStateOf(0) }` |
| Screen `rememberSaveable` | `rememberSaveableStateHolderNavEntryDecorator` |
| Screen ViewModel | `rememberViewModelStoreNavEntryDecorator` while the key remains in the stack |

Manual verification with `adb shell am kill` and restoration from Recents returned to the same screen and tab while preserving the other stacks.

### 9. Animation

Tab navigation uses `EnterTransition.None` and `ExitTransition.None` as in the four Navigation 2 `NavHost` transitions. The root uses Navigation 3 defaults. Set per-screen animations in entry metadata.

```kotlin
scope.entry<TransactionKey>(
    metadata = NavDisplay.transitionSpec { slideInHorizontally() togetherWith slideOutHorizontally() }
) { ... }
```

---

## Part III — Practice

### 1. Add a screen to an existing feature

1. Declare the key in `:api`.
   ```kotlin
   @Serializable
   data object AboutTheProgramKey : NavKey
   ```
2. Register it in `<Feature>Impl.registerEntries`.
   ```kotlin
   scope.entry<AboutTheProgramKey> { AboutTheProgramScreen(modifier = modifier) }
   ```
3. Navigate with `navigator.goTo(AboutTheProgramKey)`.

The existing `Set<FeatureApi>` binding already includes the screen.

### 2. Add a screen with arguments

```kotlin
@Serializable
data class AccountKey(val accountId: String? = null) : NavKey
```

```kotlin
scope.entry<AccountKey> { accountKey ->
    AccountScreenScreen(
        accountId = accountKey.accountId,
        onNavigateBack = { navigator.back(from = accountKey) }
    )
}
```

```kotlin
navigator.goTo(AccountKey(accountId = "42"))   // Edit
navigator.goTo(AccountKey())                   // Create
```

Use an assisted factory if the ViewModel needs the argument. See Part II, section 7.

### 3. Add a feature

See [new-module](../.agents/skills/new-module/SKILL.md) for the full checklist.

1. Add `<Name>Key.kt` in `:api` with `@Serializable`.
2. Implement `<Name>FeatureImpl : <Name>FeatureApi` with `registerEntries`.
3. Add `@Binds` in `<Name>BinderModule`.
4. Register `@Binds @IntoSet fun bind<Name>Feature(impl: <Name>FeatureApi): FeatureApi` in `app/di/FeatureNavigationModule.kt`.
5. For a new tab, add a row in `app/presenter/navigation/ScreenBottom.kt`.

### 4. Open another feature’s screen

The calling `:impl` depends on the destination `:api` and calls `navigator.goTo(OtherKey)`. Injecting another `FeatureApi` was only needed for string routes.

### 5. Common errors

| Symptom | Cause |
|---|---|
| No `NavEntry` for key | Missing `@IntoSet` in `FeatureNavigationModule` or missing `entry<Key>` |
| Duplicate registration | Two entries for one key, often a feature registering another feature's screen |
| Crash on backgrounding | Missing `@Serializable` |
| Fresh start after process death | Stack uses `remember` instead of `rememberNavBackStack` |
| ViewModel survives argument change | `hiltViewModel(...)` receives the same `NavEntry`. Check the key fields and `data class` equality. |
| Incorrect highlighted tab | `goTo` opened the screen from another tab, whose root determines selection |

### 6. Tests

| Test | Checks |
|---|---|
| `core/feature-api/.../NavExtTest` | `register` delegates to `FeatureApi.registerEntries` |
| `app/.../ScreenBottomTest` | Tab order and distinct Expenses and Income keys |
| `app/.../TopLevelBackStackTest` | `goTo`, `back`, independent stacks, returning to the start tab and `displayStack` |
| ViewModel tests (`Transaction`, `History`, `Analysis`, `Account`) | Constructor arguments from navigation |

---

## Versions and limitations

- `androidx.navigation3:navigation3-runtime` and `navigation3-ui` — **1.1.5**.
- `androidx.lifecycle:lifecycle-viewmodel-navigation3` — **2.10.0**. Version 2.11.0 needs `compileSdk 37`, also used for `targetSdk`. See [FM-132](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/132).
- Use `hilt-navigation-compose`. There is no `androidx.hilt:hilt-navigation3`.
- Deep links require manual `Intent` → keys → back stack handling and are unsupported. See [FM-93](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/93).
- Single-pane layouts only. Adaptive `Scene` and `SceneStrategy` are tracked in [FM-131](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/131).

## Key files

| File | Role |
|---|---|
| `core/feature-api/.../FeatureApi.kt` | Register `NavEntry` |
| `core/feature-api/.../Navigator.kt` | `goTo` and `back` |
| `core/feature-api/.../NavExt.kt` | `EntryProviderScope.register(featureApi, ...)` |
| `feature/*/api/.../*Key.kt` | Public `@Serializable` keys |
| `feature/*/impl/.../navigation/*FeatureImpl.kt` | Feature screen registration |
| `app/di/FeatureNavigationModule.kt` | `Set<FeatureApi>` |
| `app/presenter/navigation/RootNavDisplay.kt` | Startup, authentication and main shell |
| `app/presenter/navigation/MainNavDisplay.kt` | Tab graph |
| `app/presenter/navigation/TopLevelBackStack.kt` | Separate tab stacks |
| `app/presenter/navigation/ScreenBottom.kt` | Bottom navigation tabs |
| `app/presenter/navigation/MainKey.kt` | Shell key |
