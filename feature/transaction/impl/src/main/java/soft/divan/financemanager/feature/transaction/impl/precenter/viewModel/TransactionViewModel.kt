package soft.divan.financemanager.feature.transaction.impl.precenter.viewModel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import soft.divan.financemanager.core.data.util.generateUUID
import soft.divan.financemanager.core.domain.error.DomainError
import soft.divan.financemanager.core.domain.model.Account
import soft.divan.financemanager.core.domain.model.Category
import soft.divan.financemanager.core.domain.model.FormDraft
import soft.divan.financemanager.core.domain.model.Transaction
import soft.divan.financemanager.core.domain.model.TransactionType
import soft.divan.financemanager.core.domain.repository.FormDraftRepository
import soft.divan.financemanager.core.domain.result.DomainResult
import soft.divan.financemanager.core.domain.result.fold
import soft.divan.financemanager.core.domain.result.onSuccess
import soft.divan.financemanager.core.domain.usecase.GetAccountByIdUseCase
import soft.divan.financemanager.core.domain.usecase.GetAccountsUseCase
import soft.divan.financemanager.core.domain.utli.UiDateFormatter
import soft.divan.financemanager.feature.haptics.api.domain.HapticType
import soft.divan.financemanager.feature.haptics.api.domain.HapticsManager
import soft.divan.financemanager.feature.sounds.api.domain.SoundPlayer
import soft.divan.financemanager.feature.sounds.api.domain.SoundType
import soft.divan.financemanager.feature.transaction.impl.R
import soft.divan.financemanager.feature.transaction.impl.domain.usecase.CreateTransactionAndUpdateAccountUseCase
import soft.divan.financemanager.feature.transaction.impl.domain.usecase.DeleteTransactionAndUpdateAccountUseCase
import soft.divan.financemanager.feature.transaction.impl.domain.usecase.GetCategoriesByTypeUseCase
import soft.divan.financemanager.feature.transaction.impl.domain.usecase.GetTransactionUseCase
import soft.divan.financemanager.feature.transaction.impl.domain.usecase.UpdateTransactionAndUpdateAccountUseCase
import soft.divan.financemanager.feature.transaction.impl.precenter.mapper.toDomain
import soft.divan.financemanager.feature.transaction.impl.precenter.mapper.toUi
import soft.divan.financemanager.feature.transaction.impl.precenter.model.AccountUi
import soft.divan.financemanager.feature.transaction.impl.precenter.model.CategoryUi
import soft.divan.financemanager.feature.transaction.impl.precenter.model.EmptyReason
import soft.divan.financemanager.feature.transaction.impl.precenter.model.TransactionEvent
import soft.divan.financemanager.feature.transaction.impl.precenter.model.TransactionMode
import soft.divan.financemanager.feature.transaction.impl.precenter.model.TransactionUi
import soft.divan.financemanager.feature.transaction.impl.precenter.model.TransactionUiState
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

@HiltViewModel(assistedFactory = TransactionViewModel.Factory::class)
@Suppress("LongParameterList", "TooManyFunctions")
class TransactionViewModel @AssistedInject constructor(
    private val createTransactionAndUpdateAccountUseCase: CreateTransactionAndUpdateAccountUseCase,
    private val getAccountsUseCase: GetAccountsUseCase,
    private val getAccountByIdUseCase: GetAccountByIdUseCase,
    private val getTransactionUseCase: GetTransactionUseCase,
    private val getCategoriesUseCase: GetCategoriesByTypeUseCase,
    private val updateTransactionAndUpdateAccountUseCase: UpdateTransactionAndUpdateAccountUseCase,
    private val deleteTransactionAndUpdateAccountUseCase: DeleteTransactionAndUpdateAccountUseCase,
    private val hapticsManager: HapticsManager,
    private val soundPlayer: SoundPlayer,
    private val clock: Clock,
    savedStateHandle: SavedStateHandle,
    private val drafts: FormDraftRepository,
    @Assisted private val isIncome: Boolean,
    @Assisted private val transactionId: String?
) : ViewModel() {

    /** Создаёт [TransactionViewModel] с аргументами навигации из `TransactionKey`. */
    @AssistedFactory
    interface Factory {
        fun create(isIncome: Boolean, transactionId: String?): TransactionViewModel
    }

    private val _uiState = MutableStateFlow<TransactionUiState>(TransactionUiState.Loading)
    val uiState: StateFlow<TransactionUiState> = _uiState.asStateFlow()

    private val events = Channel<TransactionEvent>(Channel.BUFFERED)
    private val completion = MutableStateFlow<TransactionEvent?>(null)
    val eventFlow = merge(events.receiveAsFlow(), completion.filterNotNull())

    private var transactionUi: TransactionUi? = null
    private var storedFields: FormDraft.Transaction? = null
    private var restoredEdits: FormDraft.Transaction? = null
    private var accountSelected = false
    private var moneyCurrencyId: String? = null
    private var pendingReloadDraft: FormDraft.Transaction? = null
    private var dateEdit: LocalDate? = null
    private var timeEdit: LocalTime? = null
    private var categories: List<CategoryUi> = emptyList()
    private var accounts: List<AccountUi> = emptyList()
    private val draftId = savedStateHandle.get<String>(DRAFT_ID_KEY)
        ?: generateUUID().also { savedStateHandle[DRAFT_ID_KEY] = it }
    private var draftJob: Job? = null
    private var hasDraftWriteError = false

    /** Идущая загрузка: в пустом состоянии она продолжает слушать БД. */
    private var loadJob: Job? = null

    /** Идущая запись (сохранение или удаление): пока она не завершилась, новая не запускается. */
    private var writeJob: Job? = null

    /**
     * Запись прошла успешно, экран закрывается. Флаг не сбрасывается: тап, пришедший после
     * успеха, но до закрытия экрана, повторил бы операцию и ещё раз изменил баланс.
     */
    private var isWriteCompleted = false

    private val mode =
        if (transactionId == null) TransactionMode.Create else TransactionMode.Edit(transactionId)

    private val moneyRegex =
        Regex("^(0|[1-9]\\d*)(\\.\\d{0,2})?$")

    private fun publishSuccess() {
        val currentTransaction = transactionUi ?: return
        _uiState.update {
            TransactionUiState.Success(
                transaction = currentTransaction,
                categories = categories,
                accounts = accounts,
                moneyCurrencyId = moneyCurrencyId
            )
        }
    }

    /**
     * Загружает счета и категории и собирает форму. Для новой операции без счёта или категории
     * показывает [TransactionUiState.Empty] и продолжает слушать БД, пока данные не появятся.
     * Уже загруженная форма остаётся в ViewModel при повторном показе экрана.
     */
    fun load() {
        if (transactionUi != null) {
            if (hasDraftWriteError && canWrite()) persistDraft()
            return
        }
        if (loadJob?.isActive == true || isWriteCompleted) return
        loadJob = viewModelScope.launch {
            _uiState.update { TransactionUiState.Loading }
            val stored = pendingReloadDraft?.let { DomainResult.Success(it) } ?: drafts.read(draftId)
            if (stored is DomainResult.Failure) {
                showLoadError()
                return@launch
            }
            val saved = (stored as DomainResult.Success).data
            if (saved == FormDraft.Completed) {
                isWriteCompleted = true
                completion.value = TransactionEvent.TransactionSaved
                return@launch
            }
            val draft = saved as? FormDraft.Transaction
            // takeWhile, а не first { }: тот бросает исключение, если поток кончится пустым
            combine(getCategoriesUseCase(isIncome), getAccountsUseCase(), ::Pair)
                .takeWhile { (categoriesResult, accountsResult) ->
                    !applyLoaded(categoriesResult, accountsResult, draft)
                }
                .collect()
        }
    }

    /**
     * Применяет очередную выдачу счетов и категорий. Возвращает `true`, когда загрузка
     * закончена (форма собрана или показана ошибка), и `false`, если ждём данных дальше.
     */
    private suspend fun applyLoaded(
        categoriesResult: DomainResult<List<Category>>,
        accountsResult: DomainResult<List<Account>>,
        draft: FormDraft.Transaction?
    ): Boolean {
        if (categoriesResult !is DomainResult.Success || accountsResult !is DomainResult.Success) {
            val initialLoad = transactionUi == null
            if (initialLoad) showLoadError()
            return initialLoad
        }

        val current = transactionUi
        val archived = accounts.firstOrNull { it.archived && it.id == current?.accountId }
        categories = categoriesResult.data.map { it.toUi() }
        accounts = accountsResult.data.map { it.toUi() }
        return if (current != null) {
            refreshFormChoices(current, archived)
        } else {
            when (mode) {
                is TransactionMode.Create -> applyLoadedForCreate(draft)

                is TransactionMode.Edit -> {
                    initForEdit(mode.id, draft?.takeIf { it.recordId == mode.id })
                    transactionUi == null || hasValidReferences()
                }
            }
        }
    }

    /** Собирает новую операцию или, если не хватает данных, показывает пустое состояние. */
    private fun applyLoadedForCreate(draft: FormDraft.Transaction?): Boolean {
        val emptyReason = emptyReason()
        if (draft == null && emptyReason != null) {
            _uiState.update { TransactionUiState.Empty(emptyReason) }
            return false
        }
        initForCreate(draft)
        return hasValidReferences()
    }

    /** Счёт важнее категорий: его пользователь может создать сам, прямо с этого экрана. */
    private fun emptyReason(): EmptyReason? = when {
        accounts.isEmpty() -> EmptyReason.NO_ACCOUNTS
        categories.isEmpty() -> EmptyReason.NO_CATEGORIES
        else -> null
    }

    private fun initForCreate(draft: FormDraft.Transaction?) {
        val now = clock.instant()
        val accountId = draft?.accountId ?: accounts.firstOrNull()?.id.orEmpty()
        val categoryId = draft?.categoryId ?: categories.firstOrNull()?.id.orEmpty()
        val account = accounts.firstOrNull { it.id == accountId }
        moneyCurrencyId = draft?.inputCurrency()?.takeUnless {
            draft.amount == "0" && draft.moneyCurrencyId == null
        }

        transactionUi = TransactionUi(
            id = draft?.recordId ?: generateUUID(),
            accountId = accountId,
            category = findCategory(categoryId),
            amount = draft?.amount ?: "0",
            transactionDate = draft?.transactionDate ?: now,
            createdAt = draft?.createdAt ?: now,
            updatedAt = draft?.createdAt ?: now,
            currencyId = account?.currencyId.orEmpty(),
            comment = draft?.comment.orEmpty(),
            mode = TransactionMode.Create,
            targetAccountLocalId = null,
            type = if (isIncome) TransactionType.INCOME else TransactionType.EXPENSE
        )

        publishSuccess()
        if (draft == null || pendingReloadDraft != null) {
            pendingReloadDraft = null
            persistDraft()
        }
    }

    private suspend fun initForEdit(id: String, draft: FormDraft.Transaction?) {
        getTransactionUseCase(id).fold(
            onSuccess = { domainTransaction ->
                val categoryId = draft?.categoryId ?: domainTransaction.categoryId
                if (draft == null && categories.none { it.id == categoryId }) {
                    showLoadError()
                    return@fold
                }

                val stored = domainTransaction.toUi(findCategory(categoryId))
                storedFields = stored.toDraft().copy(categoryId = domainTransaction.categoryId)
                restoredEdits = draft
                accountSelected = draft?.hasAccountSelection == true
                moneyCurrencyId = draft?.inputCurrency()
                dateEdit = draft?.date
                timeEdit = draft?.time
                if (draft?.accountId == null || draft.accountId == stored.accountId) {
                    resolveArchivedAccountIfNeeded(stored.accountId)
                }
                transactionUi = if (draft == null) stored else restoreDraft(stored, draft)
                pendingReloadDraft = null
                publishSuccess()
                if (draft != null) persistDraft()
            },
            onFailure = { showLoadError() }
        )
    }

    private fun restoreDraft(stored: TransactionUi, draft: FormDraft.Transaction): TransactionUi {
        // В старом черновике могла остаться только валюта выбранного счёта. Нужен новый выбор.
        val accountId = if (draft.hasAccountSelection) draft.accountId.orEmpty() else stored.accountId
        val currencyId = if (draft.usesAccountCurrency) {
            accountCurrency(accountId).orEmpty()
        } else {
            stored.currencyId
        }
        return stored.copy(
            accountId = accountId,
            currencyId = currencyId,
            amount = draft.amount ?: stored.amount,
            transactionDate = draft.applyDateTime(stored.transactionDate),
            comment = draft.comment ?: stored.comment
        )
    }

    private fun refreshFormChoices(current: TransactionUi, archived: AccountUi?): Boolean {
        if (isWriteCompleted || writeJob?.isActive == true) return isWriteCompleted
        if (archived != null && accounts.none { it.id == archived.id }) {
            accounts = accounts + archived
        }
        val currencyId = if (current.toEditedDraft().usesAccountCurrency) {
            accountCurrency(current.accountId) ?: current.currencyId
        } else {
            current.currencyId
        }
        transactionUi = current.copy(
            category = findCategory(current.category.id),
            currencyId = currencyId
        )
        publishSuccess()
        return hasValidReferences()
    }

    private fun findCategory(id: String): CategoryUi =
        categories.firstOrNull { it.id == id } ?: CategoryUi(id = id, name = "", emoji = "")

    private fun accountCurrency(id: String): String? =
        accounts.firstOrNull { it.id == id }?.currencyId

    private fun showLoadError() {
        _uiState.update { TransactionUiState.Error(R.string.error_load_transaction) }
    }

    /**
     * Если операция ссылается на счёт, которого нет в списке для выбора (он архивный и отфильтрован
     * [GetAccountsUseCase]), подтягивает его по id и добавляет как архивный — чтобы экран показал
     * его имя. В пикере такой счёт по-прежнему недоступен для выбора.
     */
    private suspend fun resolveArchivedAccountIfNeeded(accountId: String) {
        if (accounts.any { it.id == accountId }) return

        getAccountByIdUseCase(accountId).onSuccess { account ->
            accounts = accounts + account.toUi()
        }
    }

    /**
     * Запускает запись [block], если другой записи сейчас нет и экран ещё не закрывается.
     * Вызывается с главного потока, поэтому проверка и запуск не гоняются между собой.
     */
    private fun launchWrite(block: suspend CoroutineScope.() -> Unit) {
        if (!canWrite()) return
        writeJob = viewModelScope.launch(block = block)
    }

    fun save() {
        if (!canSave()) return
        launchWrite {
            val current = transactionUi ?: return@launchWrite

            _uiState.update { TransactionUiState.Loading }

            draftJob?.join()
            val result = drafts.complete(draftId) {
                val updatedAt = clock.instant()
                when (mode) {
                    is TransactionMode.Create -> {
                        val created = current.copy(updatedAt = updatedAt).toDomain()
                        saveWithCurrentCurrency(created, current.toEditedDraft())
                    }

                    is TransactionMode.Edit -> saveEdit(
                        current,
                        current.toEditedDraft(),
                        updatedAt
                    )
                }
            }

            result.fold(
                onSuccess = {
                    isWriteCompleted = true
                    hapticsManager.perform(HapticType.SUCCESS)
                    soundPlayer.play(SoundType.COIN)
                    completion.value = TransactionEvent.TransactionSaved
                },
                onFailure = {
                    hapticsManager.perform(HapticType.ERROR)
                    val message = if (pendingReloadDraft != null) {
                        reloadAfterReferenceConflict()
                        R.string.error_transaction_changed
                    } else {
                        publishSuccess()
                        R.string.error_save
                    }
                    events.send(TransactionEvent.ShowError(message))
                }
            )
        }
    }

    private suspend fun saveEdit(
        current: TransactionUi,
        edits: FormDraft.Transaction,
        updatedAt: Instant
    ): DomainResult<Unit> = getTransactionUseCase(current.id).fold(
        onSuccess = { stored ->
            val merged = edits.applyTo(stored, updatedAt)
            val updated = if (edits.usesAccountCurrency) {
                merged.copy(currencyId = accountCurrency(merged.accountLocalId) ?: merged.currencyId)
            } else {
                merged
            }
            val baselineAmount = requireNotNull(storedFields?.amount)
            val amountChangedBySync = stored.amount.compareTo(baselineAmount.toBigDecimal()) != 0
            when {
                edits.hasAccountSelection && amountChangedBySync -> rejectReferenceConflict(edits)
                !matchesFormReferences(updated, current) -> rejectReferenceConflict(edits)
                edits.usesAccountCurrency -> saveWithCurrentCurrency(updated, edits)
                else -> updateTransactionAndUpdateAccountUseCase(updated)
            }
        },
        onFailure = { DomainResult.Failure(it) }
    )

    private fun matchesFormReferences(updated: Transaction, current: TransactionUi): Boolean {
        val sameSelection = updated.accountLocalId == current.accountId &&
            updated.categoryId == current.category.id && updated.currencyId == current.currencyId
        return sameSelection && accounts.any { it.id == updated.accountLocalId } &&
            categories.any { it.id == updated.categoryId }
    }

    private suspend fun saveWithCurrentCurrency(
        updated: Transaction,
        edits: FormDraft.Transaction
    ): DomainResult<Unit> = getAccountByIdUseCase(updated.accountLocalId).fold(
        onSuccess = { account ->
            if (account.currencyId == updated.currencyId) {
                when (mode) {
                    is TransactionMode.Create -> createTransactionAndUpdateAccountUseCase(updated)
                    is TransactionMode.Edit -> updateTransactionAndUpdateAccountUseCase(updated)
                }
            } else {
                rejectReferenceConflict(edits)
            }
        },
        onFailure = { error ->
            if (error == DomainError.NoData) {
                rejectReferenceConflict(edits)
            } else {
                DomainResult.Failure(error)
            }
        }
    )

    private fun rejectReferenceConflict(edits: FormDraft.Transaction): DomainResult<Unit> {
        // Синхронизация изменила реквизиты: пользователь должен увидеть их до записи.
        pendingReloadDraft = edits
        return DomainResult.Failure(DomainError.OperationNotAllowed)
    }

    private fun reloadAfterReferenceConflict() {
        // Берём сохранённые в памяти правки, даже если последняя запись черновика не удалась.
        loadJob?.cancel()
        transactionUi = null
        load()
    }

    fun updateComment(comment: String) {
        updateDraft { it.copy(comment = comment) }
    }

    /** Переносит операцию на дату [date]; время суток с секундами не меняется. */
    fun updateDate(date: LocalDate) {
        val current = transactionUi ?: return
        if (date == UiDateFormatter.toLocalDateTime(current.transactionDate).toLocalDate()) return

        val baseline = storedFields
        if (baseline == null) {
            updateDraft { it.copy(transactionDate = UiDateFormatter.withDate(it.transactionDate, date)) }
        } else if (canWrite()) {
            dateEdit = date.takeUnless { it == baseline.date }
            updateEditDateTime(baseline)
        }
    }

    /**
     * Ставит операции время суток [time] из пикера.
     *
     * Пикер отдаёт только часы и минуты. Если они не изменились (пользователь открыл пикер
     * и нажал «OK»), момент операции остаётся прежним, иначе её секунды обнулились бы.
     */
    fun updateTime(time: LocalTime) {
        val current = transactionUi ?: return
        val currentTime = UiDateFormatter.toLocalDateTime(current.transactionDate)
        if (time.hour == currentTime.hour && time.minute == currentTime.minute) return

        val baseline = storedFields
        if (baseline == null) {
            updateDraft { it.copy(transactionDate = UiDateFormatter.withTime(it.transactionDate, time)) }
        } else if (canWrite()) {
            timeEdit = time.takeUnless { it == baseline.time }
            updateEditDateTime(baseline)
        }
    }

    private fun updateEditDateTime(baseline: FormDraft.Transaction) {
        val storedDateTime = baseline.transactionDate ?: return
        val current = transactionUi ?: return
        transactionUi = current.copy(
            transactionDate = applyDateTime(storedDateTime, dateEdit, timeEdit)
        )
        publishSuccess()
        persistDraft()
    }

    fun onAmountInputChanged(input: String) {
        val transaction = transactionUi ?: return
        val current = transaction.amount

        val newAmount = when {
            input.isEmpty() -> "0"
            current == "0" && input.length == 2 && input[1].isDigit() -> input.last().toString()
            moneyRegex.matches(input) -> input
            else -> return
        }

        if (canWrite() && newAmount != current) {
            moneyCurrencyId = if (newAmount == storedFields?.amount) {
                if (accountSelected) storedFields?.currencyId else null
            } else {
                moneyCurrencyId ?: transaction.currencyId
            }
            updateDraft { it.copy(amount = newAmount) }
        }
    }

    fun updateCategory(category: CategoryUi) {
        updateDraft { it.copy(category = category) }
    }

    fun updateAccount(account: AccountUi) {
        if (!canWrite()) return
        if (mode is TransactionMode.Edit && moneyCurrencyId == null) {
            moneyCurrencyId = storedFields?.currencyId
        }
        accountSelected = true
        updateDraft(force = true) { it.copy(accountId = account.id, currencyId = account.currencyId) }
    }

    /** Подтверждает сумму в показанной валюте, только если выбор ещё актуален. */
    fun confirmCurrencyChange(currencyId: String) {
        val state = _uiState.value as? TransactionUiState.Success ?: return
        val isCurrentCurrency = currencyId.isNotEmpty() && currencyId == state.transaction.currencyId
        if (!canWrite() || state.currencyChangeFrom == null || !isCurrentCurrency) {
            return
        }
        moneyCurrencyId = currencyId
        publishSuccess()
        persistDraft()
    }

    private fun updateDraft(force: Boolean = false, transform: (TransactionUi) -> TransactionUi) {
        val current = transactionUi ?: return
        if (!canWrite()) return
        val updated = transform(current)
        if (updated != current || force) {
            restoredEdits = restoredEdits?.let { edits ->
                edits.copy(
                    amount = edits.amount.takeIf { updated.amount == current.amount },
                    accountId = edits.accountId.takeIf { updated.accountId == current.accountId },
                    categoryId = edits.categoryId.takeIf { updated.category.id == current.category.id },
                    currencyId = edits.currencyId.takeIf {
                        updated.accountId == current.accountId &&
                            updated.currencyId == current.currencyId
                    },
                    comment = edits.comment.takeIf { updated.comment == current.comment }
                )
            }
            transactionUi = updated
            publishSuccess()
            persistDraft()
        }
    }

    private fun persistDraft() {
        val current = transactionUi ?: return
        val draft = current.toEditedDraft()
        draftJob?.cancel()
        draftJob = viewModelScope.launch {
            drafts.write(draftId, draft).fold(
                onSuccess = { hasDraftWriteError = false },
                onFailure = {
                    if (!hasDraftWriteError && it != DomainError.NoData) {
                        events.trySend(TransactionEvent.ShowError(R.string.error_save_draft))
                        hasDraftWriteError = true
                    }
                }
            )
        }
    }

    private fun canWrite(): Boolean =
        _uiState.value is TransactionUiState.Success && !isWriteCompleted && writeJob?.isActive != true

    private fun TransactionUi.toEditedDraft(): FormDraft.Transaction {
        val includeAccount = accountSelected || mode is TransactionMode.Create
        val draft = toDraft(storedFields, restoredEdits, includeAccount)
        return draft.copy(
            moneyCurrencyId = moneyCurrencyId,
            date = dateEdit,
            time = timeEdit
        )
    }

    private fun hasValidReferences(): Boolean =
        (_uiState.value as? TransactionUiState.Success)?.hasValidReferences == true

    private fun canSave(): Boolean =
        (_uiState.value as? TransactionUiState.Success)?.isSaveEnabled == true

    /**
     * Удаляет открытую операцию по id из [mode]: правки формы в удаление не попадают, use case
     * откатывает сохранённую версию.
     */
    fun delete() {
        val editMode = mode as? TransactionMode.Edit ?: return
        launchWrite {
            draftJob?.join()
            drafts.complete(draftId) { deleteTransactionAndUpdateAccountUseCase(editMode.id) }.fold(
                onSuccess = {
                    isWriteCompleted = true
                    hapticsManager.perform(HapticType.SUCCESS)
                    completion.value = TransactionEvent.TransactionDeleted
                },
                onFailure = {
                    hapticsManager.perform(HapticType.ERROR)
                    publishSuccess()
                    events.send(TransactionEvent.ShowError(R.string.fail_delete_transaction))
                }
            )
        }
    }

    override fun onCleared() {
        if (!isWriteCompleted) drafts.discardOnExit(draftId)
        super.onCleared()
    }

    internal companion object {
        const val DRAFT_ID_KEY = "formDraftId"
    }
}

private fun TransactionUi.toDraft(
    stored: FormDraft.Transaction? = null,
    restored: FormDraft.Transaction? = null,
    includeAccount: Boolean = true
) = FormDraft.Transaction(
    recordId = id,
    createdAt = createdAt,
    amount = amount.takeUnless { it == stored?.amount && restored?.amount == null },
    accountId = accountId.takeIf { includeAccount },
    categoryId = category.id.takeUnless { it == stored?.categoryId && restored?.categoryId == null },
    currencyId = currencyId.takeIf { includeAccount },
    date = UiDateFormatter.toLocalDateTime(transactionDate).toLocalDate()
        .takeUnless { it == stored?.date },
    time = UiDateFormatter.toLocalDateTime(transactionDate).toLocalTime()
        .takeUnless { it == stored?.time },
    comment = comment.takeUnless { it == stored?.comment && restored?.comment == null },
    transactionDate = transactionDate.takeIf { stored == null }
)

private val FormDraft.Transaction.hasAccountSelection: Boolean
    get() = accountId != null || currencyId != null

private val FormDraft.Transaction.usesAccountCurrency: Boolean
    get() = hasAccountSelection || amount != null

private fun FormDraft.Transaction.inputCurrency(): String? =
    moneyCurrencyId ?: "".takeIf { usesAccountCurrency }

private fun FormDraft.Transaction.applyDateTime(stored: Instant): Instant =
    applyDateTime(stored, date, time)

private fun applyDateTime(stored: Instant, date: LocalDate?, time: LocalTime?): Instant {
    val withDate = date?.let { UiDateFormatter.withDate(stored, it) } ?: stored
    return time?.let { UiDateFormatter.withTime(withDate, it) } ?: withDate
}

private fun FormDraft.Transaction.applyTo(stored: Transaction, updatedAt: Instant): Transaction {
    return stored.copy(
        accountLocalId = accountId ?: stored.accountLocalId,
        categoryId = categoryId ?: stored.categoryId,
        currencyId = currencyId ?: stored.currencyId,
        amount = amount?.toBigDecimal() ?: stored.amount,
        transactionDate = applyDateTime(stored.transactionDate),
        comment = comment ?: stored.comment,
        updatedAt = updatedAt
    )
}
