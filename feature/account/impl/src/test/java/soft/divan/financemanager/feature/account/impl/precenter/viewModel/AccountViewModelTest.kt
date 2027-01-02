package soft.divan.financemanager.feature.account.impl.precenter.viewModel

import soft.divan.financemanager.core.domain.model.DemoMode
import soft.divan.financemanager.core.domain.model.DemoConfig
import androidx.lifecycle.SavedStateHandle

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import soft.divan.financemanager.core.domain.error.DomainError
import soft.divan.financemanager.core.domain.model.Account
import soft.divan.financemanager.core.domain.model.CurrencySymbol
import soft.divan.financemanager.core.domain.model.FormDraft
import soft.divan.financemanager.core.domain.repository.FormDraftRepository
import soft.divan.financemanager.core.domain.result.DomainResult
import soft.divan.financemanager.core.domain.result.onSuccess
import soft.divan.financemanager.feature.account.impl.R
import soft.divan.financemanager.feature.account.impl.domain.usecase.CreateAccountUseCase
import soft.divan.financemanager.feature.account.impl.domain.usecase.DeleteAccountUseCase
import soft.divan.financemanager.feature.account.impl.domain.usecase.GetAccountByIdUseCase
import soft.divan.financemanager.feature.account.impl.domain.usecase.HasAccountTransactionsUseCase
import soft.divan.financemanager.feature.account.impl.domain.usecase.UpdateAccountUseCase
import soft.divan.financemanager.feature.account.impl.precenter.model.AccountEvent
import soft.divan.financemanager.feature.account.impl.precenter.model.AccountMode
import soft.divan.financemanager.feature.account.impl.precenter.model.AccountUiState
import soft.divan.financemanager.feature.haptics.api.domain.HapticType
import soft.divan.financemanager.feature.haptics.api.domain.HapticsManager
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

/**
 * Тесты [AccountViewModel].
 *
 * Одноразовые эффекты (навигация/тосты) проверяются через `eventFlow`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountViewModelTest {

    private val createAccountUseCase = mockk<CreateAccountUseCase>()
    private val updateAccountUseCase = mockk<UpdateAccountUseCase>()
    private val getAccountByIdUseCase = mockk<GetAccountByIdUseCase>()
    private val deleteAccountUseCase = mockk<DeleteAccountUseCase>()
    private val hasAccountTransactionsUseCase = mockk<HasAccountTransactionsUseCase>()
    private val hapticsManager = mockk<HapticsManager>(relaxUnitFun = true)
    private val now = Instant.parse("2024-06-01T08:15:30.250Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val drafts = mockk<FormDraftRepository>(relaxUnitFun = true)
    private val storedDrafts = mutableMapOf<String, FormDraft>()

    private val domainAccount = Account(
        id = "local-1",
        name = "Cash",
        balance = BigDecimal("100.50"),
        currencyId = "rub-id",
        createdAt = Instant.parse("2024-01-01T00:00:00Z"),
        updatedAt = Instant.parse("2024-01-01T00:00:00Z")
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { drafts.read(any()) } answers {
            DomainResult.Success(storedDrafts[firstArg<String>()])
        }
        coEvery { drafts.write(any(), any()) } answers {
            storedDrafts[firstArg()] = secondArg()
            DomainResult.Success(Unit)
        }
        coEvery { drafts.complete(any(), any()) } coAnswers {
            val id = firstArg<String>()
            secondArg<suspend () -> DomainResult<Unit>>().invoke().onSuccess {
                storedDrafts[id] = FormDraft.Completed
            }
        }
        coEvery { hasAccountTransactionsUseCase(any()) } returns DomainResult.Success(false)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createModeViewModel(
        handle: SavedStateHandle = SavedStateHandle(),
        demo: DemoConfig? = null
    ) = viewModel(null, handle, demo)

    private fun editModeViewModel(
        id: String = "local-1",
        handle: SavedStateHandle = SavedStateHandle()
    ) = viewModel(id, handle)

    private fun viewModel(
        id: String?,
        handle: SavedStateHandle,
        demo: DemoConfig? = null
    ) = AccountViewModel(
        createAccountUseCase = createAccountUseCase,
        updateAccountUseCase = updateAccountUseCase,
        getAccountByIdUseCase = getAccountByIdUseCase,
        deleteAccountUseCase = deleteAccountUseCase,
        hasAccountTransactionsUseCase = hasAccountTransactionsUseCase,
        hapticsManager = hapticsManager,
        clock = clock,
        savedStateHandle = handle,
        drafts = drafts,
        accountId = id,
        demoConfig = demo
    ).also { it.loadAccount() }

    private fun CoroutineScope.subscribe(vm: AccountViewModel): Job =
        launch(UnconfinedTestDispatcher()) { vm.uiState.collect {} }

    private fun successState(vm: AccountViewModel) =
        vm.uiState.value as AccountUiState.Success

    @Test
    fun `public demo fixes account currency to USD`() = runTest {
        val demo = DemoConfig(DemoMode.Public)
        val handle = SavedStateHandle()
        val vm = createModeViewModel(handle, demo)
        val job = subscribe(vm)
        vm.updateCurrency(CurrencySymbol.RUB.id)
        assertThat(successState(vm).account.currencyId).isEqualTo(CurrencySymbol.USD.id)
        assertThat(successState(vm).currencyEditable).isFalse()
        vm.updateName("Travel")
        vm.onBalanceInputChanged("25.")
        val restored = createModeViewModel(restoredHandle(handle), demo)
        assertThat(successState(restored).account).isEqualTo(successState(vm).account)
        assertThat(successState(restored).currencyEditable).isFalse()
        job.cancel()
    }

    /* ---------- create mode ---------- */

    @Test
    fun `create form survives a gap between state collectors`() = runTest {
        val vm = createModeViewModel()
        val firstCollector = subscribe(vm)
        vm.updateName("Поездки")
        vm.onBalanceInputChanged("25.")
        val draft = successState(vm).account
        firstCollector.cancel()
        advanceTimeBy(6_000)

        val secondCollector = subscribe(vm)
        vm.loadAccount()
        runCurrent()

        assertThat(successState(vm).account).isEqualTo(draft)
        secondCollector.cancel()
    }

    private fun restoredHandle(handle: SavedStateHandle): SavedStateHandle {
        val key = AccountViewModel.DRAFT_ID_KEY
        assertThat(handle.keys()).containsExactly(key)
        return SavedStateHandle(mapOf(key to handle.get<String>(key)))
    }

    @Test
    fun `create form restores UUID and raw input into a new ViewModel`() = runTest {
        val handle = SavedStateHandle()
        val original = createModeViewModel(handle)
        original.updateName("Поездки")
        original.onBalanceInputChanged("25.")
        original.updateCurrency(CurrencySymbol.USD.id)

        val restored = createModeViewModel(restoredHandle(handle))

        assertThat(successState(restored).account).isEqualTo(successState(original).account)
    }

    @Test
    fun `restoring a completed create form closes it without saving again`() = runTest {
        coEvery { createAccountUseCase(any()) } returns DomainResult.Success(Unit)
        val handle = SavedStateHandle()
        val original = createModeViewModel(handle)
        original.updateName("Резерв")
        original.createAccount()

        val restored = createModeViewModel(restoredHandle(handle))
        val events = mutableListOf<AccountEvent>()
        val listener = launch(UnconfinedTestDispatcher()) { restored.eventFlow.collect { events += it } }
        restored.createAccount()

        assertThat(events).containsExactly(AccountEvent.Saved)
        coVerify(exactly = 1) { createAccountUseCase(any()) }
        listener.cancel()
    }

    @Test
    fun `completion is replayed to the same ViewModel after collector cancellation`() = runTest {
        coEvery { createAccountUseCase(any()) } returns DomainResult.Success(Unit)
        val vm = createModeViewModel()
        val firstEvents = mutableListOf<AccountEvent>()
        val first = launch(UnconfinedTestDispatcher()) { vm.eventFlow.collect { firstEvents += it } }
        vm.createAccount()
        runCurrent()
        assertThat(firstEvents).containsExactly(AccountEvent.Saved)
        first.cancel()

        val newEvents = mutableListOf<AccountEvent>()
        val second = launch(UnconfinedTestDispatcher()) { vm.eventFlow.collect { newEvents += it } }
        runCurrent()
        assertThat(newEvents).containsExactly(AccountEvent.Saved)
        coVerify(exactly = 1) { createAccountUseCase(any()) }
        second.cancel()
    }

    @Test
    fun `edit form restores input and reloads the account restrictions`() = runTest {
        coEvery { getAccountByIdUseCase("local-1") } returns DomainResult.Success(domainAccount)
        val handle = SavedStateHandle()
        val original = editModeViewModel(handle = handle)
        original.updateName("Резерв")
        original.onBalanceInputChanged("0.50")
        coEvery { hasAccountTransactionsUseCase("local-1") } returns DomainResult.Success(true)

        val restored = editModeViewModel(handle = restoredHandle(handle))

        assertThat(successState(restored).account).isEqualTo(successState(original).account)
        assertThat(successState(restored).hasTransactions).isTrue()
    }

    @Test
    fun `edit restores the name without undoing a balance update in the database`() = runTest {
        coEvery { getAccountByIdUseCase("local-1") } returns DomainResult.Success(domainAccount)
        val handle = SavedStateHandle()
        editModeViewModel(handle = handle).updateName("Резерв")
        coEvery { getAccountByIdUseCase("local-1") } returns
            DomainResult.Success(domainAccount.copy(balance = BigDecimal("200")))

        val restored = editModeViewModel(handle = restoredHandle(handle))

        assertThat(successState(restored).account.name).isEqualTo("Резерв")
        assertThat(successState(restored).account.balance).isEqualTo("200")
    }

    @Test
    fun `restored name edit survives later sync even if its value matched during restoration`() =
        runTest {
            coEvery { getAccountByIdUseCase("local-1") } returns DomainResult.Success(domainAccount)
            coEvery { updateAccountUseCase(any()) } returns DomainResult.Success(Unit)
            val handle = SavedStateHandle()
            editModeViewModel(handle = handle).updateName("Резерв")
            coEvery { getAccountByIdUseCase("local-1") } returns
                DomainResult.Success(domainAccount.copy(name = "Резерв"))
            val restored = editModeViewModel(handle = restoredHandle(handle))
            coEvery { getAccountByIdUseCase("local-1") } returns
                DomainResult.Success(domainAccount.copy(name = "Синхронизация"))

            restored.createAccount()

            coVerify(exactly = 1) { updateAccountUseCase(match { it.name == "Резерв" }) }
        }

    @Test
    fun `balance edit requires a second save after sync changes the balance`() = runTest {
        coEvery { getAccountByIdUseCase("local-1") } returns DomainResult.Success(domainAccount)
        coEvery { updateAccountUseCase(any()) } returns DomainResult.Success(Unit)
        val vm = editModeViewModel()
        vm.onBalanceInputChanged("120")
        val synced = domainAccount.copy(balance = BigDecimal("150"))
        coEvery { getAccountByIdUseCase("local-1") } returns DomainResult.Success(synced)

        vm.createAccount()
        coVerify(exactly = 0) { updateAccountUseCase(any()) }
        assertThat(successState(vm).account.balance).isEqualTo("120")
        vm.createAccount()
        coVerify(exactly = 1) { updateAccountUseCase(match { it.balance == BigDecimal("120") }) }
    }

    @Test
    fun `balance edit accepts a scale change in the stored balance`() = runTest {
        coEvery { getAccountByIdUseCase("local-1") } returns DomainResult.Success(domainAccount)
        coEvery { updateAccountUseCase(any()) } returns DomainResult.Success(Unit)
        val vm = editModeViewModel()
        vm.onBalanceInputChanged("120")
        val synced = domainAccount.copy(balance = BigDecimal("100.500"))
        coEvery { getAccountByIdUseCase("local-1") } returns DomainResult.Success(synced)

        vm.createAccount()
        coVerify(exactly = 1) { updateAccountUseCase(match { it.balance == BigDecimal("120") }) }
    }

    @Test
    fun `currency edit requires seeing the latest balance before saving`() = runTest {
        coEvery { getAccountByIdUseCase("local-1") } returns DomainResult.Success(domainAccount)
        coEvery { updateAccountUseCase(any()) } returns DomainResult.Success(Unit)
        val vm = editModeViewModel()
        vm.updateCurrency(CurrencySymbol.EUR.id)
        val synced = domainAccount.copy(balance = BigDecimal("150.00"))
        coEvery { getAccountByIdUseCase("local-1") } returns DomainResult.Success(synced)

        vm.createAccount()
        coVerify(exactly = 0) { updateAccountUseCase(any()) }
        assertThat(successState(vm).account.balance).isEqualTo("150")
        assertThat(successState(vm).account.currencyId).isEqualTo(CurrencySymbol.EUR.id)
        vm.createAccount()
        coVerify(exactly = 1) {
            updateAccountUseCase(
                match { it.balance == synced.balance && it.currencyId == CurrencySymbol.EUR.id }
            )
        }
    }

    @Test
    fun `a balance edit cannot be saved in a currency changed by sync`() = runTest {
        coEvery { getAccountByIdUseCase("local-1") } returns DomainResult.Success(domainAccount)
        coEvery { updateAccountUseCase(any()) } returns DomainResult.Success(Unit)
        val vm = editModeViewModel()
        vm.onBalanceInputChanged("25.")
        coEvery { getAccountByIdUseCase("local-1") } returns
            DomainResult.Success(domainAccount.copy(currencyId = CurrencySymbol.EUR.id))

        vm.createAccount()

        coVerify(exactly = 0) { updateAccountUseCase(any()) }
        assertThat(successState(vm).account.balance).isEqualTo("25.")
        assertThat(successState(vm).account.currencyId).isEqualTo(CurrencySymbol.EUR.id)
        assertThat(successState(vm).currencyChangeFrom).isEqualTo(domainAccount.currencyId)
        vm.createAccount()
        coVerify(exactly = 0) { updateAccountUseCase(any()) }
        vm.confirmCurrencyChange(CurrencySymbol.EUR.id)
        vm.createAccount()
        coVerify(exactly = 1) {
            updateAccountUseCase(
                match { it.balance == BigDecimal("25") && it.currencyId == CurrencySymbol.EUR.id }
            )
        }
    }

    @Test
    fun `zero balance keeps its currency and reverting the balance clears the warning`() = runTest {
        coEvery { getAccountByIdUseCase("local-1") } returns DomainResult.Success(domainAccount)
        val handle = SavedStateHandle()
        editModeViewModel(handle = handle).onBalanceInputChanged("")
        coEvery { getAccountByIdUseCase("local-1") } returns
            DomainResult.Success(domainAccount.copy(currencyId = CurrencySymbol.USD.id))
        val restored = editModeViewModel(handle = restoredHandle(handle))
        assertThat(successState(restored).account.balance).isEqualTo("0")
        assertThat(successState(restored).currencyChangeFrom).isEqualTo(domainAccount.currencyId)
        restored.onBalanceInputChanged("100.5")
        assertThat(successState(restored).currencyChangeFrom).isNull()
    }

    @Test
    fun `restored balance keeps its input currency through a second sync`() = runTest {
        coEvery { getAccountByIdUseCase("local-1") } returns DomainResult.Success(domainAccount)
        coEvery { updateAccountUseCase(any()) } returns DomainResult.Success(Unit)
        val handle = SavedStateHandle()
        editModeViewModel(handle = handle).onBalanceInputChanged("25.")
        coEvery { getAccountByIdUseCase("local-1") } returns
            DomainResult.Success(domainAccount.copy(currencyId = CurrencySymbol.USD.id))
        val restored = editModeViewModel(handle = restoredHandle(handle))
        assertThat(successState(restored).currencyChangeFrom).isEqualTo(domainAccount.currencyId)
        restored.createAccount()
        coVerify(exactly = 0) { updateAccountUseCase(any()) }
        restored.confirmCurrencyChange(CurrencySymbol.USD.id)
        coEvery { getAccountByIdUseCase("local-1") } returns
            DomainResult.Success(domainAccount.copy(currencyId = CurrencySymbol.EUR.id))
        restored.createAccount()
        coVerify(exactly = 0) { updateAccountUseCase(any()) }
        assertThat(successState(restored).currencyChangeFrom).isEqualTo(CurrencySymbol.USD.id)
        assertThat(successState(restored).account.currencyId).isEqualTo(CurrencySymbol.EUR.id)
    }

    @Test
    fun `saving a live name edit preserves a balance updated after loading`() = runTest {
        coEvery { getAccountByIdUseCase("local-1") } returns DomainResult.Success(domainAccount)
        coEvery { updateAccountUseCase(any()) } returns DomainResult.Success(Unit)
        val vm = editModeViewModel()
        val firstCollector = subscribe(vm)
        vm.updateName("Резерв")
        firstCollector.cancel()
        advanceTimeBy(6_000)
        coEvery { getAccountByIdUseCase("local-1") } returns
            DomainResult.Success(domainAccount.copy(balance = BigDecimal("200")))

        val secondCollector = subscribe(vm)
        vm.loadAccount()
        assertThat(successState(vm).account.name).isEqualTo("Резерв")
        vm.createAccount()

        coVerify(exactly = 1) {
            updateAccountUseCase(match { it.name == "Резерв" && it.balance == BigDecimal("200") })
        }
        secondCollector.cancel()
    }

    @Test
    fun `draft storage failure reports once and keeps the latest name in memory`() = runTest {
        val vm = createModeViewModel()
        coEvery { drafts.write(any(), any()) } returns DomainResult.Failure(DomainError.Unknown(null))
        val events = mutableListOf<AccountEvent>()
        val listener = launch(UnconfinedTestDispatcher()) { vm.eventFlow.collect { events += it } }

        vm.updateName("Новый")
        vm.updateName("Новый счёт")

        assertThat(successState(vm).account.name).isEqualTo("Новый счёт")
        assertThat(events).containsExactly(AccountEvent.ShowError(R.string.error_save_draft))
        listener.cancel()
    }

    @Test
    fun `create mode starts with blank account and RUB currency`() = runTest {
        val vm = createModeViewModel()
        val job = subscribe(vm)

        val state = successState(vm)
        assertThat(state.mode).isEqualTo(AccountMode.Create)
        assertThat(state.account.name).isEmpty()
        assertThat(state.account.balance).isEqualTo("0")
        assertThat(state.account.currencyId).isEqualTo(CurrencySymbol.RUB.id)
        assertThat(UUID.fromString(state.account.id)).isNotNull()

        job.cancel()
    }

    @Test
    fun `createAccount in create mode saves and emits Saved with success haptic`() = runTest {
        coEvery { createAccountUseCase(any()) } returns DomainResult.Success(Unit)
        val vm = createModeViewModel()
        val job = subscribe(vm)
        val events = mutableListOf<AccountEvent>()
        val eventsJob = launch(UnconfinedTestDispatcher()) { vm.eventFlow.collect { events += it } }

        vm.updateName("New account")
        vm.createAccount()

        coVerify(exactly = 1) { createAccountUseCase(match { it.name == "New account" }) }
        verify(exactly = 1) { hapticsManager.perform(HapticType.SUCCESS) }
        assertThat(events).containsExactly(AccountEvent.Saved)

        job.cancel()
        eventsJob.cancel()
    }

    @Test
    fun `createAccount failure emits ShowError with error haptic and restores state`() = runTest {
        coEvery { createAccountUseCase(any()) } returns
            DomainResult.Failure(DomainError.NetworkUnavailable)
        val vm = createModeViewModel()
        val job = subscribe(vm)
        val events = mutableListOf<AccountEvent>()
        val eventsJob = launch(UnconfinedTestDispatcher()) { vm.eventFlow.collect { events += it } }

        vm.createAccount()

        verify(exactly = 1) { hapticsManager.perform(HapticType.ERROR) }
        assertThat(events).containsExactly(AccountEvent.ShowError(R.string.error_save))
        assertThat(vm.uiState.value).isInstanceOf(AccountUiState.Success::class.java)

        job.cancel()
        eventsJob.cancel()
    }

    /* ---------- edit mode ---------- */

    @Test
    fun `edit mode loads account by id`() = runTest {
        coEvery { getAccountByIdUseCase("local-1") } returns DomainResult.Success(domainAccount)
        val vm = editModeViewModel()
        val job = subscribe(vm)

        val state = successState(vm)
        assertThat(state.mode).isEqualTo(AccountMode.Edit("local-1"))
        assertThat(state.account.name).isEqualTo("Cash")
        assertThat(state.account.balance).isEqualTo("100.5")

        job.cancel()
    }

    @Test
    fun `edit mode marks hasTransactions true when account has operations`() = runTest {
        coEvery { getAccountByIdUseCase("local-1") } returns DomainResult.Success(domainAccount)
        coEvery { hasAccountTransactionsUseCase("local-1") } returns DomainResult.Success(true)
        val vm = editModeViewModel()
        val job = subscribe(vm)

        assertThat(successState(vm).hasTransactions).isTrue()

        job.cancel()
    }

    @Test
    fun `edit mode keeps hasTransactions false when check fails`() = runTest {
        coEvery { getAccountByIdUseCase("local-1") } returns DomainResult.Success(domainAccount)
        coEvery { hasAccountTransactionsUseCase("local-1") } returns
            DomainResult.Failure(DomainError.Unknown(null))
        val vm = editModeViewModel()
        val job = subscribe(vm)

        assertThat(successState(vm).hasTransactions).isFalse()

        job.cancel()
    }

    @Test
    fun `edit mode shows error when account load fails`() = runTest {
        coEvery { getAccountByIdUseCase("local-1") } returns
            DomainResult.Failure(DomainError.NoData)
        val vm = editModeViewModel()
        val job = subscribe(vm)

        assertThat(vm.uiState.value).isEqualTo(AccountUiState.Error(R.string.error_load_account))

        job.cancel()
    }

    @Test
    fun `create mode shows error when draft read fails`() = runTest {
        coEvery { drafts.read(any()) } returns DomainResult.Failure(DomainError.Unknown(null))
        val vm = createModeViewModel()
        val job = subscribe(vm)

        assertThat(vm.uiState.value).isEqualTo(AccountUiState.Error(R.string.error_load_draft))

        job.cancel()
    }

    @Test
    fun `edit mode shows error and skips account load when draft read fails`() = runTest {
        coEvery { drafts.read(any()) } returns DomainResult.Failure(DomainError.Unknown(null))
        val vm = editModeViewModel()
        val job = subscribe(vm)

        assertThat(vm.uiState.value).isEqualTo(AccountUiState.Error(R.string.error_load_draft))
        coVerify(exactly = 0) { getAccountByIdUseCase(any()) }

        job.cancel()
    }

    @Test
    fun `createAccount in edit mode calls update use case`() = runTest {
        coEvery { getAccountByIdUseCase("local-1") } returns DomainResult.Success(domainAccount)
        coEvery { updateAccountUseCase(any()) } returns DomainResult.Success(Unit)
        val vm = editModeViewModel()
        val job = subscribe(vm)

        vm.createAccount()

        coVerify(exactly = 1) { updateAccountUseCase(match { it.id == "local-1" }) }
        coVerify(exactly = 0) { createAccountUseCase(any()) }

        job.cancel()
    }

    @Test
    fun `editing keeps seconds of creation time`() = runTest {
        val withSeconds = domainAccount.copy(createdAt = Instant.parse("2024-01-01T10:20:30.456Z"))
        coEvery { getAccountByIdUseCase("local-1") } returns DomainResult.Success(withSeconds)
        val saved = slot<Account>()
        coEvery { updateAccountUseCase(capture(saved)) } returns DomainResult.Success(Unit)
        val vm = editModeViewModel()
        val job = subscribe(vm)

        vm.updateName("Card")
        vm.createAccount()

        assertThat(saved.captured.createdAt).isEqualTo(withSeconds.createdAt)
        assertThat(saved.captured.updatedAt).isEqualTo(now)

        job.cancel()
    }

    @Test
    fun `create mode stamps both timestamps from the clock`() = runTest {
        val saved = slot<Account>()
        coEvery { createAccountUseCase(capture(saved)) } returns DomainResult.Success(Unit)
        val vm = createModeViewModel()
        val job = subscribe(vm)

        vm.createAccount()

        assertThat(saved.captured.createdAt).isEqualTo(now)
        assertThat(saved.captured.updatedAt).isEqualTo(now)

        job.cancel()
    }

    /* ---------- input handling ---------- */

    @Test
    fun `updateName changes account name in state`() = runTest {
        val vm = createModeViewModel()
        val job = subscribe(vm)

        vm.updateName("Wallet")

        assertThat(successState(vm).account.name).isEqualTo("Wallet")

        job.cancel()
    }

    @Test
    fun `updateCurrency changes currency in state`() = runTest {
        val vm = createModeViewModel()
        val job = subscribe(vm)

        vm.updateCurrency(CurrencySymbol.USD.id)

        assertThat(successState(vm).account.currencyId).isEqualTo(CurrencySymbol.USD.id)

        job.cancel()
    }

    @Test
    fun `balance input accepts valid money values`() = runTest {
        val vm = createModeViewModel()
        val job = subscribe(vm)

        vm.onBalanceInputChanged("123.45")

        assertThat(successState(vm).account.balance).isEqualTo("123.45")

        job.cancel()
    }

    @Test
    fun `balance input replaces leading zero with typed digit`() = runTest {
        val vm = createModeViewModel()
        val job = subscribe(vm)

        vm.onBalanceInputChanged("05")

        assertThat(successState(vm).account.balance).isEqualTo("5")

        job.cancel()
    }

    @Test
    fun `empty balance input resets to zero`() = runTest {
        val vm = createModeViewModel()
        val job = subscribe(vm)

        vm.onBalanceInputChanged("123.45")
        vm.onBalanceInputChanged("")

        assertThat(successState(vm).account.balance).isEqualTo("0")

        job.cancel()
    }

    @Test
    fun `invalid balance input is ignored`() = runTest {
        val vm = createModeViewModel()
        val job = subscribe(vm)

        vm.onBalanceInputChanged("12.3")
        vm.onBalanceInputChanged("abc")
        vm.onBalanceInputChanged("1.234")

        assertThat(successState(vm).account.balance).isEqualTo("12.3")

        job.cancel()
    }

    /* ---------- delete ---------- */

    @Test
    fun `delete in edit mode emits Deleted with success haptic`() = runTest {
        coEvery { getAccountByIdUseCase("local-1") } returns DomainResult.Success(domainAccount)
        coEvery { deleteAccountUseCase("local-1") } returns DomainResult.Success(Unit)
        val vm = editModeViewModel()
        val job = subscribe(vm)
        val events = mutableListOf<AccountEvent>()
        val eventsJob = launch(UnconfinedTestDispatcher()) { vm.eventFlow.collect { events += it } }

        vm.delete()

        verify(exactly = 1) { hapticsManager.perform(HapticType.SUCCESS) }
        assertThat(events).containsExactly(AccountEvent.Deleted)

        job.cancel()
        eventsJob.cancel()
    }

    @Test
    fun `delete failure emits ShowError with error haptic`() = runTest {
        coEvery { getAccountByIdUseCase("local-1") } returns DomainResult.Success(domainAccount)
        coEvery { deleteAccountUseCase("local-1") } returns
            DomainResult.Failure(DomainError.Unknown(null))
        val vm = editModeViewModel()
        val job = subscribe(vm)
        val events = mutableListOf<AccountEvent>()
        val eventsJob = launch(UnconfinedTestDispatcher()) { vm.eventFlow.collect { events += it } }

        vm.delete()

        verify(exactly = 1) { hapticsManager.perform(HapticType.ERROR) }
        assertThat(events).hasSize(1)
        assertThat(events.first()).isInstanceOf(AccountEvent.ShowError::class.java)

        job.cancel()
        eventsJob.cancel()
    }

    /* ---------- повторные нажатия ---------- */

    @Test
    fun `repeated save while saving creates the account once`() = runTest {
        val saving = CompletableDeferred<DomainResult<Unit>>()
        coEvery { createAccountUseCase(any()) } coAnswers { saving.await() }
        val vm = createModeViewModel()
        val job = subscribe(vm)

        vm.createAccount()
        vm.createAccount()
        saving.complete(DomainResult.Success(Unit))

        coVerify(exactly = 1) { createAccountUseCase(any()) }

        job.cancel()
    }

    @Test
    fun `save after a successful save is ignored until the screen closes`() = runTest {
        coEvery { createAccountUseCase(any()) } returns DomainResult.Success(Unit)
        val vm = createModeViewModel()
        val job = subscribe(vm)
        val events = mutableListOf<AccountEvent>()
        val eventsJob = launch(UnconfinedTestDispatcher()) { vm.eventFlow.collect { events += it } }

        vm.createAccount()
        vm.createAccount()

        coVerify(exactly = 1) { createAccountUseCase(any()) }
        assertThat(events).containsExactly(AccountEvent.Saved)

        job.cancel()
        eventsJob.cancel()
    }

    @Test
    fun `save is allowed again after a failure`() = runTest {
        coEvery { createAccountUseCase(any()) } returnsMany listOf(
            DomainResult.Failure(DomainError.Unknown(null)),
            DomainResult.Success(Unit)
        )
        val vm = createModeViewModel()
        val job = subscribe(vm)

        vm.createAccount()
        vm.createAccount()

        coVerify(exactly = 2) { createAccountUseCase(any()) }

        job.cancel()
    }

    @Test
    fun `repeated delete after success deletes once and blocks save`() = runTest {
        coEvery { getAccountByIdUseCase("local-1") } returns DomainResult.Success(domainAccount)
        coEvery { deleteAccountUseCase("local-1") } returns DomainResult.Success(Unit)
        val vm = editModeViewModel()
        val job = subscribe(vm)

        vm.delete()
        vm.delete()
        vm.createAccount()

        coVerify(exactly = 1) { deleteAccountUseCase(any()) }
        coVerify(exactly = 0) { updateAccountUseCase(any()) }

        job.cancel()
    }

    @Test
    fun `delete in create mode does nothing`() = runTest {
        val vm = createModeViewModel()
        val job = subscribe(vm)

        vm.delete()

        coVerify(exactly = 0) { deleteAccountUseCase(any()) }

        job.cancel()
    }
}
