# Architecture Guidelines

## Core Principles
*   **Clean Architecture:** Maintain strict separation between Data, Domain, and Presentation layers.
*   **MVVM:** Use ViewModel to manage UI state and handle business logic via UseCases.
*   **Unidirectional Data Flow (UDF):** State flows down, events flow up.
*   **Offline-First:** Room database is the Single Source of Truth (SSOT). Network is for synchronization.

## Layer Responsibilities
*   **Presentation (`feature:*:impl`):** Compose screens and ViewModels. ViewModels map Domain models to UiState.
    A feature's `:impl` may also hold feature-local `domain` (use cases, repository interfaces) and `data`
    (repository implementations, e.g. over DataStore) packages; the same layer rules apply inside it.
*   **Domain (`core:domain`):** Pure Kotlin. Contains Entities, UseCases, and Repository interfaces. No dependencies on Android or Data layers.
*   **Data (`core:data`, `core:database`, `core:network`):** Implements Repository interfaces. Handles DTO→Entity→Domain mapping.

## ViewModel reference pattern for MVVM/UDF

### Screen contract

*   **State.** Model immutable `UiState` as a sealed interface or sealed class.
    Expose `val uiState: StateFlow<UiState>`. Keep any `MutableStateFlow` private and
    expose its read-only view with `asStateFlow()`. The [Compose screen](compose.md)
    collects state with `collectAsStateWithLifecycle()` and passes values and callbacks
    to the content composable.
*   **Actions.** Route filter changes and retries to ViewModel methods. For taps that
    navigate directly, pass callbacks from the screen registration to the content.
    Keep calls to `Navigator` in `FeatureImpl`.
*   **Arguments.** Declare arguments on a serializable [NavKey](navigation.md) in the
    `:api` module. Pass them from the `entry` to the screen, where
    `hiltViewModel<VM, VM.Factory> { it.create(...) }` creates the ViewModel.
    Use [Hilt](di.md) with `@HiltViewModel(assistedFactory = VM.Factory::class)`,
    an `@AssistedFactory` and `@Assisted` parameters in the `@AssistedInject` constructor.
    Navigation 3 does not populate `SavedStateHandle` with these arguments.
*   **One-off effects.** For a noncritical message such as a snackbar, use a private
    `Channel<Effect>(Channel.BUFFERED)` and expose the flow returned by `receiveAsFlow()`.
    A lifecycle change can interrupt the screen after it receives an effect but before
    it displays the message. Keep critical results in restorable state until the screen
    explicitly acknowledges handling them.

### Loading, retries and subscription lifetime

Start in `Loading`. In the ViewModel, use `fold` to map a [DomainResult](../domain-result.md)
to screen state. For lists, map a nonempty result to `Success` with UI models, an empty
result to `EmptyData`, and a `Failure` to `Error`. Display the error message from the state.

Use `combine` to join the request parameters with a separate retry signal. Assigning the
same value to a `StateFlow` does not trigger a reload. When a parameter changes or the user
retries, `flatMapLatest` cancels the previous subscription and starts a new one with the
current parameters. To emit `Loading` on every request, put `onStart` on the inner flow
inside `flatMapLatest`.

For a [flow](coroutines.md) needed only while the screen observes it, use
`stateIn(viewModelScope, SharingStarted.WhileSubscribed(DEFAULT_STOP_TIMEOUT_MS), UiState.Loading)`.
The first subscriber starts upstream collection. After the last subscriber leaves,
collection stops once the timeout expires. Run writes and other work that must finish
without subscribers independently of `uiState` collection. In a [test](testing.md) using
`WhileSubscribed`, launch a collector in a separate coroutine and cancel it at the end.
Reading `uiState.value` alone does not start collection.

### How [HistoryViewModel][history-vm] works today

1.  [HistoryFeatureImpl][history-feature] registers `entry<HistoryKey>` and passes
    `isIncome` from [HistoryKey][history-key] to [HistoryScreen][history-screen].
    The screen calls `factory.create(isIncome = isIncome)`. The ViewModel passes this
    flag (`true` for income, `false` for expenses) and a `Period` to `GetTransactionsByPeriodUseCase`.
2.  In `init`, `observeDateChanges()` starts collection with `launchIn(viewModelScope)`.
    Collection continues without screen subscribers because this implementation does
    not use `WhileSubscribed`. The ViewModel stores dates separately from
    [HistoryUiState][history-state]. The screen collects `uiState`, `startDate` and
    `endDate` with `collectAsStateWithLifecycle()`.
3.  The initial period runs from the first day of the current month through today.
    [HistoryActions][history-actions] connects date selection to `updateStartDate`
    and `updateEndDate`, and links `onRetry` in both `Error` and `EmptyData` to
    `reloadData()`. A retry increments `_reloadTrigger` without changing the dates.
    Both paths send the date pair through `combine` to `flatMapLatest`. The outer
    `onStart` precedes `flatMapLatest`, so it sets `Loading` only when collection
    starts. On date changes and retries, the previous state remains visible until
    the next result arrives.
4.  On success, an empty source list yields `EmptyData` and a nonempty list yields
    `Success`. `GetSumTransactionsUseCase` totals the original list. The screen lists
    only transactions with a known category. On failure, the ViewModel emits
    `Error(R.string.error_loading)`, but the screen currently displays `R.string.error_unknown`.
5.  Callbacks from `HistoryFeatureImpl` handle navigation to a transaction, to analysis
    and back. This ViewModel exposes no one-off effect flow.

[HistoryViewModelTest][history-tests] covers list mapping, totals, transactions with
unknown categories, `EmptyData`, `Error`, forwarding `isIncome` and retaining dates on retry.

[history-vm]: ../../feature/history/impl/src/main/java/soft/divan/financemanager/feature/history/impl/precenter/viewModel/HistoryViewModel.kt
[history-feature]: ../../feature/history/impl/src/main/java/soft/divan/financemanager/feature/history/impl/navigation/HistoryFeatureImpl.kt
[history-key]: ../../feature/history/api/src/main/java/soft/divan/financemanager/feature/history/api/HistoryKey.kt
[history-screen]: ../../feature/history/impl/src/main/java/soft/divan/financemanager/feature/history/impl/precenter/screens/HistoryScreen.kt
[history-state]: ../../feature/history/impl/src/main/java/soft/divan/financemanager/feature/history/impl/precenter/model/HistoryUiState.kt
[history-actions]: ../../feature/history/impl/src/main/java/soft/divan/financemanager/feature/history/impl/precenter/model/HistoryActions.kt
[history-tests]: ../../feature/history/impl/src/test/java/soft/divan/financemanager/feature/history/impl/precenter/viewModel/HistoryViewModelTest.kt

## Repeated Taps
*   Every ViewModel action that writes (save, delete, sign in, clear data) is guarded against a
    repeated call **by state, not by a timer**: while a write runs, a new one does not start
    (`writeJob?.isActive`). If the write is not idempotent, the screen also stops accepting
    actions after success, while it is closing (a sticky flag like `isWriteCompleted`). An
    "in progress" flag alone is not enough: a Room write takes milliseconds, so the second tap
    arrives after success but before the screen closes. A retry is allowed after a failure.
    Reference: `TransactionViewModel.launchWrite`.
*   Don't make a sticky flag for an idempotent action (e.g. guest sign-in): a one-shot event can
    be lost, and a repeated tap is then the only way forward.
*   A dialog answer is accepted only while the dialog is shown (`AuthViewModel.onMergeConfirm`);
    a long operation sets its "busy" state synchronously, before the first suspension, and
    other actions check it (`AuthViewModel.idleContent`).
*   The UI also disables the button while the action runs (`TopBarModel.isActionEnabled`), but
    that is only feedback: the real guard lives in the ViewModel.
*   Launching an external Activity (`ActivityResultLauncher.launch`) is guarded by a
    `rememberSaveable` flag reset in the result callback.
*   Navigation is guarded in `Navigator` (see `navigation.md`). Every guard needs a test: two
    calls in a row → the use case is called once.

## Feature Boundaries
*   Features must be isolated. Communication between features happens through `:api` modules.
*   **Refactoring Restriction:** Do not rename public APIs or change package structures without explicit request.

## Safety
*   Avoid "God" classes.
*   Business logic is forbidden in the UI layer.
*   Never expose Retrofit `Response` or Room `Entity` objects to the UI layer.
