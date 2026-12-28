package soft.divan.financemanager.feature.transaction.impl.precenter.viewModel

import androidx.lifecycle.SavedStateHandle
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Before
import soft.divan.financemanager.core.domain.model.Account
import soft.divan.financemanager.core.domain.model.Category
import soft.divan.financemanager.core.domain.model.CurrencySymbol
import soft.divan.financemanager.core.domain.model.FormDraft
import soft.divan.financemanager.core.domain.model.Transaction
import soft.divan.financemanager.core.domain.model.TransactionType
import soft.divan.financemanager.core.domain.repository.FormDraftRepository
import soft.divan.financemanager.core.domain.result.DomainResult
import soft.divan.financemanager.core.domain.result.onSuccess
import soft.divan.financemanager.core.domain.usecase.GetAccountByIdUseCase
import soft.divan.financemanager.core.domain.usecase.GetAccountsUseCase
import soft.divan.financemanager.feature.haptics.api.domain.HapticsManager
import soft.divan.financemanager.feature.sounds.api.domain.SoundPlayer
import soft.divan.financemanager.feature.transaction.impl.domain.usecase.CreateTransactionAndUpdateAccountUseCase
import soft.divan.financemanager.feature.transaction.impl.domain.usecase.DeleteTransactionAndUpdateAccountUseCase
import soft.divan.financemanager.feature.transaction.impl.domain.usecase.GetCategoriesByTypeUseCase
import soft.divan.financemanager.feature.transaction.impl.domain.usecase.GetTransactionUseCase
import soft.divan.financemanager.feature.transaction.impl.domain.usecase.UpdateTransactionAndUpdateAccountUseCase
import soft.divan.financemanager.feature.transaction.impl.precenter.model.TransactionUiState
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
abstract class TransactionViewModelTestFixture {

    protected val createUseCase = mockk<CreateTransactionAndUpdateAccountUseCase>()
    protected val getAccountsUseCase = mockk<GetAccountsUseCase>()
    protected val getAccountByIdUseCase = mockk<GetAccountByIdUseCase>()
    protected val getTransactionUseCase = mockk<GetTransactionUseCase>()
    protected val getCategoriesUseCase = mockk<GetCategoriesByTypeUseCase>()
    protected val updateUseCase = mockk<UpdateTransactionAndUpdateAccountUseCase>()
    protected val deleteUseCase = mockk<DeleteTransactionAndUpdateAccountUseCase>()
    protected val hapticsManager = mockk<HapticsManager>(relaxUnitFun = true)
    protected val drafts = mockk<FormDraftRepository>(relaxUnitFun = true)
    protected val storedDrafts = mutableMapOf<String, FormDraft>()
    protected val soundPlayer = mockk<SoundPlayer>(relaxUnitFun = true)
    protected val now = Instant.parse("2024-06-01T08:15:30.250Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    protected val zone = ZoneId.systemDefault()

    protected val account = Account(
        id = "a1",
        name = "Cash",
        balance = BigDecimal("100"),
        currencyId = CurrencySymbol.RUB.id,
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH
    )

    protected val category = Category(
        id = "cat-1",
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
        name = "Food",
        emoji = "🍔",
        isIncome = false
    )

    protected val domainTransaction = Transaction(
        id = "t1",
        accountLocalId = "a1",
        targetAccountLocalId = null,
        currencyId = CurrencySymbol.RUB.id,
        categoryId = "cat-1",
        amount = BigDecimal("42"),
        type = TransactionType.EXPENSE,
        transactionDate = Instant.parse("2024-03-07T12:30:00Z"),
        comment = "lunch",
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH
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
        every { getCategoriesUseCase(any()) } returns
            flowOf(DomainResult.Success(listOf(category)))
        every { getAccountsUseCase() } returns flowOf(DomainResult.Success(listOf(account)))
        coEvery { getAccountByIdUseCase(account.id) } returns DomainResult.Success(account)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    protected fun restoredHandle(handle: SavedStateHandle): SavedStateHandle {
        val key = TransactionViewModel.DRAFT_ID_KEY
        assertThat(handle.keys()).containsExactly(key)
        return SavedStateHandle(mapOf(key to handle.get<String>(key)))
    }

    protected fun createModeViewModel(handle: SavedStateHandle = SavedStateHandle()) =
        viewModel(null, handle)

    protected fun editModeViewModel(
        id: String = "t1",
        handle: SavedStateHandle = SavedStateHandle()
    ) = viewModel(id, handle)

    private fun viewModel(id: String?, handle: SavedStateHandle) = TransactionViewModel(
        createTransactionAndUpdateAccountUseCase = createUseCase,
        getAccountsUseCase = getAccountsUseCase,
        getAccountByIdUseCase = getAccountByIdUseCase,
        getTransactionUseCase = getTransactionUseCase,
        getCategoriesUseCase = getCategoriesUseCase,
        updateTransactionAndUpdateAccountUseCase = updateUseCase,
        deleteTransactionAndUpdateAccountUseCase = deleteUseCase,
        hapticsManager = hapticsManager,
        soundPlayer = soundPlayer,
        clock = clock,
        savedStateHandle = handle,
        drafts = drafts,
        isIncome = false,
        transactionId = id
    ).also { it.load() }

    protected fun TestScope.subscribe(vm: TransactionViewModel): Job =
        launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }

    protected fun success(vm: TransactionViewModel) =
        vm.uiState.value as TransactionUiState.Success
}
