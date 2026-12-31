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

## Эталон ViewModel для MVVM/UDF

### Контракт экрана

*   **Состояние.** Опиши неизменяемый `UiState` через `sealed interface` или `sealed class`.
    ViewModel публикует `val uiState: StateFlow<UiState>`. Если нужен `MutableStateFlow`,
    оставь его приватным и открой только `asStateFlow()`. [Экран Compose](compose.md) собирает
    состояние через `collectAsStateWithLifecycle()` и передаёт в контент значения и обработчики.
*   **Действия.** Изменение фильтра и повтор загрузки направляй в методы ViewModel.
    Для прямых переходов по нажатию передавай в контент callbacks из регистрации экрана.
    Вызовы `Navigator` остаются в `FeatureImpl`.
*   **Аргументы.** Объяви поля в сериализуемом [NavKey](navigation.md) модуля `:api`.
    Из `entry` передай их экрану, оттуда вызови `hiltViewModel<VM, VM.Factory> { it.create(...) }`.
    Для [Hilt](di.md) укажи `@HiltViewModel(assistedFactory = VM.Factory::class)`,
    `@AssistedFactory` и аргументы `@Assisted` в конструкторе `@AssistedInject`.
    В `SavedStateHandle` аргументов Navigation 3 нет.
*   **Одноразовые эффекты.** Для некритичного сообщения, например Snackbar, подойдёт
    приватный `Channel<Effect>(Channel.BUFFERED)` с публичным `receiveAsFlow()`.
    При смене жизненного цикла экран может получить эффект и прекратить обработку до показа.
    Если результат нельзя потерять, храни его в сохраняемом состоянии и очищай только
    после явного подтверждения обработки от экрана.

### Загрузка, повтор и срок подписки

Начни с `Loading`. В ViewModel разбери [DomainResult](../domain-result.md) через `fold`.
Для списка преобразуй успешный ответ с данными в `Success` с UI-моделями, пустой — в
`EmptyData`, а `Failure` — в `Error` с сообщением для экрана. Отображай сообщение из состояния.

Объедини параметры и отдельный сигнал повтора через `combine`. Присваивание прежнего значения
в `StateFlow` не вызовет повторную загрузку. При изменении параметров или сигнале повтора
`flatMapLatest` отменит предыдущее наблюдение и запустит новое с текущими параметрами.
Если нужен `Loading` на каждый запрос, добавь `onStart` к внутреннему потоку в `flatMapLatest`.

Для [потока](coroutines.md), который нужен только пока экран наблюдает данные, рекомендуем
`stateIn(viewModelScope, SharingStarted.WhileSubscribed(DEFAULT_STOP_TIMEOUT_MS), UiState.Loading)`.
Первый подписчик запускает сбор данных. После ухода последнего сбор остановится по истечении
тайм-аута. Записи и другие операции, которые должны завершиться без подписчиков, запускай
независимо от сбора `uiState`. В [тесте](testing.md) для `WhileSubscribed` запусти отдельную
корутину с `collect` и отмени её в конце. Чтение `uiState.value` само по себе сбор не запускает.

### Как сейчас работает [HistoryViewModel][history-vm]

1.  [HistoryFeatureImpl][history-feature] регистрирует `entry<HistoryKey>` и передаёт
    `isIncome` из [HistoryKey][history-key] в [HistoryScreen][history-screen]. Экран вызывает
    `factory.create(isIncome = isIncome)`. ViewModel передаёт этот флаг вместе с `Period`
    в `GetTransactionsByPeriodUseCase` (`true` для доходов, `false` для расходов).
2.  В `init` метод `observeDateChanges()` запускает наблюдение через `launchIn(viewModelScope)`.
    Оно продолжается и без подписчиков экрана. Здесь нет `WhileSubscribed`. Даты хранятся
    отдельно от [HistoryUiState][history-state]. Экран собирает три потока через
    `collectAsStateWithLifecycle()` — `uiState`, `startDate` и `endDate`.
3.  Начальный период охватывает дни с первого числа текущего месяца по сегодня.
    Через [HistoryActions][history-actions] экран связывает выбор дат с `updateStartDate`
    и `updateEndDate`, а `onRetry` из `Error` и `EmptyData` — с `reloadData()`.
    Повтор увеличивает `_reloadTrigger`, сохраняя даты. В обоих случаях `combine` передаёт
    пару дат в `flatMapLatest`. Внешний `onStart` стоит перед `flatMapLatest`, поэтому
    `Loading` выставляется при старте наблюдения. При смене дат и повторе до нового
    результата остаётся предыдущее состояние.
4.  При успехе пустой исходный список даёт `EmptyData`, непустой — `Success`.
    `GetSumTransactionsUseCase` считает сумму по исходному списку. В отображаемый список
    попадают только операции с известной категорией. При ошибке ViewModel передаёт
    `Error(R.string.error_loading)`, но экран сейчас показывает `R.string.error_unknown`.
5.  Переходы к операции, анализу и назад выполняются через callbacks из `HistoryFeatureImpl`.
    Потока одноразовых эффектов у этой ViewModel нет.

[HistoryViewModelTest][history-tests] проверяет список и сумму, пропуск неизвестной категории,
`EmptyData`, `Error`, передачу `isIncome` и сохранение выбранных дат при повторе.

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
