package soft.divan.financemanager.feature.account.impl.precenter.viewModel

import soft.divan.financemanager.core.domain.model.DemoMode
import soft.divan.financemanager.core.domain.model.DemoConfig
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import soft.divan.financemanager.core.domain.model.Const.DEFAULT_STOP_TIMEOUT_MS
import soft.divan.financemanager.core.domain.model.CurrencySymbol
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
import java.util.UUID

@HiltViewModel(assistedFactory = AccountViewModel.Factory::class)
@Suppress("LongParameterList")
class AccountViewModel @AssistedInject constructor(
    private val createAccountUseCase: CreateAccountUseCase,
    private val updateAccountUseCase: UpdateAccountUseCase,
    private val getAccountByIdUseCase: GetAccountByIdUseCase,
    private val deleteAccountUseCase: DeleteAccountUseCase,
    private val hasAccountTransactionsUseCase: HasAccountTransactionsUseCase,
    private val hapticsManager: HapticsManager,
    private val clock: Clock,
    @Assisted private val accountId: String?,
    private val demoConfig: DemoConfig? = null
) : ViewModel() {

    /** Создаёт [AccountViewModel] с аргументом навигации из `AccountKey`. */
    @AssistedFactory
    interface Factory {
        fun create(accountId: String?): AccountViewModel
    }

    private val _uiState = MutableStateFlow<AccountUiState>(AccountUiState.Loading)
    val uiState: StateFlow<AccountUiState> = _uiState
        .onStart { loadAccount() }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(DEFAULT_STOP_TIMEOUT_MS),
            AccountUiState.Loading
        )

    private val _eventFlow = MutableSharedFlow<AccountEvent>()
    val eventFlow = _eventFlow.asSharedFlow()

    private var account: AccountUi? = null
    private var hasTransactions: Boolean = false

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
                currencyEditable = demoConfig?.mode != DemoMode.Public
            )
        }
    }

    fun loadAccount() {
        _uiState.update { AccountUiState.Loading }

        when (mode) {
            is AccountMode.Create -> initForCreate()
            is AccountMode.Edit -> loadAccount(mode.id)
        }
    }

    private fun initForCreate() {
        val now = clock.instant()
        account = AccountUi(
            id = UUID.randomUUID().toString(),
            name = "",
            balance = "0",
            currencyId = if (demoConfig?.mode == DemoMode.Public) {
                CurrencySymbol.USD.id
            } else {
                CurrencySymbol.RUB.id
            },
            createdAt = now,
            updatedAt = now
        )

        publishSuccess()
    }

    private fun loadAccount(accountId: String) {
        viewModelScope.launch {
            _uiState.update { AccountUiState.Loading }
            getAccountByIdUseCase(accountId).fold(
                onSuccess = {
                    account = it.toUi()
                    hasTransactions =
                        hasAccountTransactionsUseCase(accountId).getOrNull() ?: false
                    publishSuccess()
                },
                onFailure = { _uiState.update { AccountUiState.Error(R.string.error_save) } }
            )
        }
    }

    fun updateName(name: String) {
        account = account?.copy(name = name)
        publishSuccess()
    }

    fun onBalanceInputChanged(input: String) {
        val current = account?.balance ?: "0"

        val newBalance = when {
            input.isEmpty() -> "0"
            current == "0" && input.length == 2 && input[1].isDigit() -> input.last().toString()
            moneyRegex.matches(input) -> input
            else -> return
        }

        account = account?.copy(balance = newBalance)
        publishSuccess()
    }

    fun updateCurrency(currencyId: String) {
        if (demoConfig?.mode == DemoMode.Public) return
        account = account?.copy(currencyId = currencyId)
        publishSuccess()
    }

    /**
     * Запускает запись [block], если другой записи сейчас нет и экран ещё не закрывается.
     * Вызывается с главного потока, поэтому проверка и запуск не гоняются между собой.
     */
    private fun launchWrite(block: suspend CoroutineScope.() -> Unit) {
        if (isWriteCompleted || writeJob?.isActive == true) return
        writeJob = viewModelScope.launch(block = block)
    }

    fun createAccount() {
        launchWrite {
            val current = account ?: return@launchWrite

            _uiState.update { AccountUiState.Loading }

            val updated = current.copy(updatedAt = clock.instant())

            val result = when (mode) {
                is AccountMode.Create -> createAccountUseCase(updated.toDomain())
                is AccountMode.Edit -> updateAccountUseCase(updated.toDomain())
            }

            result.fold(
                onSuccess = {
                    isWriteCompleted = true
                    hapticsManager.perform(HapticType.SUCCESS)
                    _eventFlow.emit(AccountEvent.Saved)
                },
                onFailure = {
                    hapticsManager.perform(HapticType.ERROR)
                    _eventFlow.emit(AccountEvent.ShowError(R.string.error_save))
                    publishSuccess()
                }
            )
        }
    }

    fun delete() {
        launchWrite {
            val id = account?.id ?: return@launchWrite
            if (mode !is AccountMode.Edit) return@launchWrite

            deleteAccountUseCase(id).fold(
                onSuccess = {
                    isWriteCompleted = true
                    hapticsManager.perform(HapticType.SUCCESS)
                    _eventFlow.emit(AccountEvent.Deleted)
                },
                onFailure = {
                    hapticsManager.perform(HapticType.ERROR)
                    _eventFlow.emit(AccountEvent.ShowError(R.string.error_delete))
                    publishSuccess()
                }
            )
        }
    }
}
