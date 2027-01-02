package soft.divan.financemanager.feature.account.impl.precenter.viewModel

import soft.divan.financemanager.core.domain.model.DemoMode
import soft.divan.financemanager.core.domain.model.DemoConfig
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
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import soft.divan.financemanager.core.domain.error.DomainError
import soft.divan.financemanager.core.domain.model.CurrencySymbol
import soft.divan.financemanager.core.domain.model.FormDraft
import soft.divan.financemanager.core.domain.repository.FormDraftRepository
import soft.divan.financemanager.core.domain.result.DomainResult
import soft.divan.financemanager.core.domain.result.fold
import soft.divan.financemanager.core.domain.result.getOrNull
import soft.divan.financemanager.feature.account.impl.R
import soft.divan.financemanager.feature.account.impl.domain.usecase.CreateAccountUseCase
import soft.divan.financemanager.feature.account.impl.domain.usecase.DeleteAccountUseCase
import soft.divan.financemanager.feature.account.impl.domain.usecase.GetAccountByIdUseCase
import soft.divan.financemanager.feature.account.impl.domain.usecase.HasAccountTransactionsUseCase
import soft.divan.financemanager.feature.account.impl.domain.usecase.UpdateAccountUseCase
import soft.divan.financemanager.feature.account.impl.precenter.mapper.toDomain
import soft.divan.financemanager.feature.account.impl.precenter.mapper.toUi
import soft.divan.financemanager.feature.account.impl.precenter.model.AccountEvent
import soft.divan.financemanager.feature.account.impl.precenter.model.AccountMode
import soft.divan.financemanager.feature.account.impl.precenter.model.AccountUi
import soft.divan.financemanager.feature.account.impl.precenter.model.AccountUiState
import soft.divan.financemanager.feature.haptics.api.domain.HapticType
import soft.divan.financemanager.feature.haptics.api.domain.HapticsManager
import java.time.Clock
import java.time.Instant
import java.util.UUID

@HiltViewModel(assistedFactory = AccountViewModel.Factory::class)
@Suppress("LongParameterList", "TooManyFunctions")
class AccountViewModel @AssistedInject constructor(
    private val createAccountUseCase: CreateAccountUseCase,
    private val updateAccountUseCase: UpdateAccountUseCase,
    private val getAccountByIdUseCase: GetAccountByIdUseCase,
    private val deleteAccountUseCase: DeleteAccountUseCase,
    private val hasAccountTransactionsUseCase: HasAccountTransactionsUseCase,
    private val hapticsManager: HapticsManager,
    private val clock: Clock,
    savedStateHandle: SavedStateHandle,
    private val drafts: FormDraftRepository,
    @Assisted private val accountId: String?,
    private val demoConfig: DemoConfig? = null
) : ViewModel() {

    /** Создаёт [AccountViewModel] с аргументом навигации из `AccountKey`. */
    @AssistedFactory
    interface Factory {
        fun create(accountId: String?): AccountViewModel
    }

    private val _uiState = MutableStateFlow<AccountUiState>(AccountUiState.Loading)
    val uiState: StateFlow<AccountUiState> = _uiState.asStateFlow()

    private val events = Channel<AccountEvent>(Channel.BUFFERED)
    private val completion = MutableStateFlow<AccountEvent?>(null)
    val eventFlow = merge(events.receiveAsFlow(), completion.filterNotNull())

    private var account: AccountUi? = null
    private var storedAccount: AccountUi? = null
    private var restoredEdits: FormDraft.Account? = null
    private var moneyCurrencyId: String? = null
    private var pendingAccount: AccountUi? = null
    private var hasTransactions: Boolean = false
    private val draftId = savedStateHandle.get<String>(DRAFT_ID_KEY)
        ?: UUID.randomUUID().toString().also { savedStateHandle[DRAFT_ID_KEY] = it }
    private var loadJob: Job? = null
    private var draftJob: Job? = null
    private var hasDraftWriteError = false

    /** Идущая запись (сохранение или удаление): пока она не завершилась, новая не запускается. */
    private var writeJob: Job? = null

    /**
     * Запись прошла успешно, экран закрывается. Флаг не сбрасывается: тап, пришедший после
     * успеха, но до закрытия экрана, отправил бы на сервер второй запрос.
     */
    private var isWriteCompleted = false

    private val mode =
        if (accountId == null) AccountMode.Create else AccountMode.Edit(accountId)

    private val moneyRegex =
        Regex("^(0|[1-9]\\d*)(\\.\\d{0,2})?$")

    private fun publishSuccess() {
        val currentAccount = account ?: return
        _uiState.update {
            AccountUiState.Success(
                account = currentAccount,
                mode = mode,
                hasTransactions = hasTransactions,
                currencyEditable = demoConfig?.mode != DemoMode.Public,
                moneyCurrencyId = moneyCurrencyId
            )
        }
    }

    /** Загружает форму при первом показе или после ошибки. */
    fun loadAccount() {
        if (loadJob?.isActive == true || isWriteCompleted) return
        if (account != null) {
            if (hasDraftWriteError && canWrite()) persistDraft()
            return
        }
        loadJob = viewModelScope.launch {
            _uiState.update { AccountUiState.Loading }
            drafts.read(draftId).fold(
                onSuccess = { draft ->
                    if (draft == FormDraft.Completed) {
                        isWriteCompleted = true
                        completion.value = AccountEvent.Saved
                        return@fold
                    }
                    val saved = draft as? FormDraft.Account
                    when (mode) {
                        is AccountMode.Create -> initForCreate(saved)

                        is AccountMode.Edit -> {
                            loadAccount(mode.id, saved?.takeIf { it.recordId == mode.id })
                        }
                    }
                },
                onFailure = { _uiState.update { AccountUiState.Error(R.string.error_load_draft) } }
            )
        }
    }

    private fun initForCreate(draft: FormDraft.Account?) {
        moneyCurrencyId = draft?.inputCurrency()?.takeUnless {
            draft.balance == "0" && draft.moneyCurrencyId == null
        }
        val now = clock.instant()
        account = AccountUi(
            id = draft?.recordId ?: UUID.randomUUID().toString(),
            name = draft?.name.orEmpty(),
            balance = draft?.balance ?: "0",
            currencyId = draft?.currencyId ?: if (demoConfig?.mode == DemoMode.Public) {
                CurrencySymbol.USD.id
            } else {
                CurrencySymbol.RUB.id
            },
            createdAt = draft?.createdAt ?: now,
            updatedAt = draft?.createdAt ?: now
        )

        publishSuccess()
        if (draft == null) persistDraft()
    }

    private suspend fun loadAccount(accountId: String, draft: FormDraft.Account?) {
        getAccountByIdUseCase(accountId).fold(
            onSuccess = {
                val stored = it.toUi()
                hasTransactions = hasAccountTransactionsUseCase(accountId).getOrNull() ?: false
                storedAccount = stored
                restoredEdits = draft
                moneyCurrencyId = draft?.inputCurrency()
                account = stored.copy(
                    name = draft?.name ?: stored.name,
                    balance = draft?.balance ?: stored.balance,
                    currencyId = draft?.currencyId ?: stored.currencyId
                )
                publishSuccess()
            },
            onFailure = { _uiState.update { AccountUiState.Error(R.string.error_load_account) } }
        )
    }

    fun updateName(name: String) {
        updateDraft { it.copy(name = name) }
    }

    fun onBalanceInputChanged(input: String) {
        val currentAccount = account ?: return
        val current = currentAccount.balance

        val newBalance = when {
            input.isEmpty() -> "0"
            current == "0" && input.length == 2 && input[1].isDigit() -> input.last().toString()
            moneyRegex.matches(input) -> input
            else -> return
        }

        if (canWrite() && newBalance != current) {
            moneyCurrencyId = if (newBalance == storedAccount?.balance) {
                null
            } else {
                moneyCurrencyId ?: currentAccount.currencyId
            }
            updateDraft { it.copy(balance = newBalance) }
        }
    }

    fun updateCurrency(currencyId: String) {
        if (demoConfig?.mode == DemoMode.Public) return
        updateDraft { it.copy(currencyId = currencyId) }
    }

    /** Подтверждает баланс в показанной валюте, только если выбор ещё актуален. */
    fun confirmCurrencyChange(currencyId: String) {
        val state = _uiState.value as? AccountUiState.Success ?: return
        if (!canWrite() || state.currencyChangeFrom == null || currencyId != state.account.currencyId) {
            return
        }
        moneyCurrencyId = currencyId
        publishSuccess()
        persistDraft()
    }

    private fun updateDraft(transform: (AccountUi) -> AccountUi) {
        val current = account ?: return
        if (!canWrite()) return
        val updated = transform(current)
        if (updated != current) {
            restoredEdits = restoredEdits?.let { edits ->
                edits.copy(
                    name = edits.name.takeIf { updated.name == current.name },
                    balance = edits.balance.takeIf { updated.balance == current.balance },
                    currencyId = edits.currencyId.takeIf { updated.currencyId == current.currencyId }
                )
            }
            account = updated
            publishSuccess()
            persistDraft()
        }
    }

    private fun persistDraft() {
        val current = account ?: return
        val draft = current.toDraft(storedAccount, restoredEdits, moneyCurrencyId)
        draftJob?.cancel()
        draftJob = viewModelScope.launch {
            drafts.write(draftId, draft).fold(
                onSuccess = { hasDraftWriteError = false },
                onFailure = {
                    if (!hasDraftWriteError && it != DomainError.NoData) {
                        events.trySend(AccountEvent.ShowError(R.string.error_save_draft))
                        hasDraftWriteError = true
                    }
                }
            )
        }
    }

    private fun canWrite(): Boolean =
        _uiState.value is AccountUiState.Success && !isWriteCompleted && writeJob?.isActive != true

    /**
     * Запускает запись [block], если другой записи сейчас нет и экран ещё не закрывается.
     * Вызывается с главного потока, поэтому проверка и запуск не гоняются между собой.
     */
    private fun launchWrite(block: suspend CoroutineScope.() -> Unit) {
        if (!canWrite()) return
        writeJob = viewModelScope.launch(block = block)
    }

    fun createAccount() {
        if ((_uiState.value as? AccountUiState.Success)?.currencyChangeFrom != null) return
        launchWrite {
            val current = account ?: return@launchWrite

            _uiState.update { AccountUiState.Loading }

            draftJob?.join()
            val result = drafts.complete(draftId) {
                val updatedAt = clock.instant()
                when (mode) {
                    is AccountMode.Create -> {
                        createAccountUseCase(current.copy(updatedAt = updatedAt).toDomain())
                    }

                    is AccountMode.Edit -> saveEdit(
                        mode.id,
                        current.toDraft(storedAccount, restoredEdits, moneyCurrencyId),
                        updatedAt
                    )
                }
            }

            result.fold(
                onSuccess = {
                    isWriteCompleted = true
                    hapticsManager.perform(HapticType.SUCCESS)
                    completion.value = AccountEvent.Saved
                },
                onFailure = {
                    hapticsManager.perform(HapticType.ERROR)
                    val latest = pendingAccount
                    if (latest != null) {
                        pendingAccount = null
                        val edits = current.toDraft(storedAccount, restoredEdits, moneyCurrencyId)
                        storedAccount = latest
                        restoredEdits = edits
                        account = latest.copy(
                            name = edits.name ?: latest.name,
                            balance = edits.balance ?: latest.balance,
                            currencyId = edits.currencyId ?: latest.currencyId
                        )
                        publishSuccess()
                        persistDraft()
                        events.send(AccountEvent.ShowError(R.string.error_account_changed))
                    } else {
                        publishSuccess()
                        events.send(AccountEvent.ShowError(R.string.error_save))
                    }
                }
            )
        }
    }

    private suspend fun saveEdit(
        id: String,
        edits: FormDraft.Account,
        updatedAt: Instant
    ): DomainResult<Unit> = getAccountByIdUseCase(id).fold(
        onSuccess = { stored ->
            val baseline = requireNotNull(storedAccount)
            val balance = edits.balance?.toBigDecimal() ?: stored.balance
            val currencyId = edits.currencyId ?: stored.currencyId
            val moneyEdited = edits.balance != null || edits.currencyId != null
            val moneyChangedBySync = stored.balance.compareTo(baseline.balance.toBigDecimal()) != 0 ||
                stored.currencyId != baseline.currencyId
            if (moneyEdited && moneyChangedBySync) {
                pendingAccount = stored.toUi()
                return@fold DomainResult.Failure(DomainError.OperationNotAllowed)
            }
            updateAccountUseCase(
                stored.copy(
                    name = edits.name ?: stored.name,
                    balance = balance,
                    currencyId = currencyId,
                    updatedAt = updatedAt
                )
            )
        },
        onFailure = { DomainResult.Failure(it) }
    )

    fun delete() {
        launchWrite {
            val id = account?.id ?: return@launchWrite
            if (mode !is AccountMode.Edit) return@launchWrite

            draftJob?.join()
            drafts.complete(draftId) { deleteAccountUseCase(id) }.fold(
                onSuccess = {
                    isWriteCompleted = true
                    hapticsManager.perform(HapticType.SUCCESS)
                    completion.value = AccountEvent.Deleted
                },
                onFailure = {
                    hapticsManager.perform(HapticType.ERROR)
                    publishSuccess()
                    events.send(AccountEvent.ShowError(R.string.error_delete))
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

private fun AccountUi.toDraft(
    stored: AccountUi?,
    restored: FormDraft.Account?,
    moneyCurrencyId: String?
) = FormDraft.Account(
    recordId = id,
    createdAt = createdAt,
    name = name.takeUnless { it == stored?.name && restored?.name == null },
    balance = balance.takeUnless { it == stored?.balance && restored?.balance == null },
    currencyId = currencyId.takeUnless { it == stored?.currencyId && restored?.currencyId == null },
    moneyCurrencyId = moneyCurrencyId
)

private fun FormDraft.Account.inputCurrency(): String? =
    balance?.let { moneyCurrencyId.orEmpty() }
