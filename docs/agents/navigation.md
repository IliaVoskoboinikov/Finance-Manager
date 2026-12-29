# Navigation

**English** · [Русский](navigation.ru.md)

The project uses **Navigation 3** (`androidx.navigation3`). See [details and diagrams](../navigation3.md).

## Keys and routes

- Address each screen with a `NavKey` declared in the feature's `:api` module.
  Keys must be `@Serializable` so the back stack can survive process death.
- Pass arguments as key fields (`data class TransactionKey(val isIncome: Boolean, ...)`).
  Avoid string routes, manual concatenation and `navArgument`.

## Feature boundaries

- Implement `FeatureApi.registerEntries(scope, navigator, modifier)` and register only the
  feature's own screens in `entryProvider`. Register each key once.
- Use `navigator.goTo(OtherKey)` to navigate to another feature and `navigator.back(from = ownKey)`
  to return. Get the key from `entry<XKey> { key -> … }`. Both operations are idempotent.
  If the target key is already on the stack, `goTo` returns to it without adding a duplicate.
  If it is on top, nothing happens. `back(from)` does nothing once the screen is closed.
  A double tap therefore cannot open a screen twice or close another screen.
  Only the host handles system back with `back()`. Features cannot access `NavBackStack` or `NavDisplay`.
- Add a new feature to the graph via `@Binds @IntoSet` in `app/di/FeatureNavigationModule.kt`.

## Host

- `app` owns the root back stack (`RootNavDisplay`, startup → sign-in → main screen)
  and the tab stacks (`TopLevelBackStack`, one stack per tab).
- Create stacks with `rememberNavBackStack` to survive process death.
- Always pass `rememberSaveableStateHolderNavEntryDecorator()` and
  `rememberViewModelStoreNavEntryDecorator()` to `NavDisplay`.
- When the lock screen temporarily replaces the graph, preserve its state.
  `LocalDataHost` wraps the graph in the holder's `SaveableStateProvider`.
  Navigation 3 clears a ViewModel when its key leaves the stack. Removing the entire
  `NavDisplay` leaves those ViewModels alive. The graph therefore uses its own store
  (`MainGraphViewModel`). A session reset wipes both the holder state and the store.
  Observe the data generation via `ObserveLocalDataGenerationUseCase` for the reset signal.
  A lock-screen event can be lost when the screen leaves composition early or when a
  background sign-out wipes data without showing the lock.

## ViewModel arguments

`SavedStateHandle` does not contain navigation arguments. For a ViewModel that needs arguments,
use `@HiltViewModel(assistedFactory = ...)` and `@Assisted`. Call
`hiltViewModel<VM, VM.Factory> { it.create(...) }` from the screen.

## Graph annotations (`compose-nav-graph`)

The build generates the graph from annotations. See [graph generation](../nav-graph.md).
Annotate each new screen and transition.

- Put `@NavDestination(route = ScreenKey::class)` on the screen's `@Composable` function in `:impl`.
  Edges require both keys. Putting annotations on keys in `:api` would introduce
  `:api → :api` dependencies that fail `assertModuleGraph`.
- Repeat `@NavEdge(to = OtherKey::class, label = "…")` for every `goTo` from the screen.
  Specify `from` explicitly for host-owned transitions (`RootNavDisplay`).
- Put `@NavPreview(route = ScreenKey::class, primary = true)` alongside `@Preview` to render a thumbnail.
  Keep previews free of DI. Render `XContent(mock)` because `XScreen()` uses `hiltViewModel()`
  and fails in headless rendering. See [Lottie, YCharts and hardware APIs](../nav-graph.md)
  for details about `android.hardware.*`.
- After changing the graph, run `./gradlew navDump` and commit the updated `*/nav/*.nav` files.
  `./gradlew navCheck` checks annotations against the code. A mismatch fails the `nav-graph` CI job.
