package soft.divan.financemanager.feature.transaction.impl.precenter.viewModel

import androidx.lifecycle.SavedStateHandle
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import soft.divan.financemanager.core.domain.error.DomainError
import soft.divan.financemanager.core.domain.model.Account
import soft.divan.financemanager.core.domain.model.AccountStatus
import soft.divan.financemanager.core.domain.model.CurrencySymbol
import soft.divan.financemanager.core.domain.model.FormDraft
import soft.divan.financemanager.core.domain.result.DomainResult
import soft.divan.financemanager.feature.transaction.impl.R
import soft.divan.financemanager.feature.transaction.impl.precenter.model.TransactionEvent
import soft.divan.financemanager.feature.transaction.impl.precenter.model.TransactionUiState
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

@OptIn(ExperimentalCoroutinesApi::class)
class TransactionViewModelDraftTest : TransactionViewModelTestFixture() {

    @Test
    fun `create form survives a gap between state collectors`() = runTest {
        val vm = createModeViewModel()
        val firstCollector = subscribe(vm)
        vm.updateComment("Обед")
        vm.onAmountInputChanged("25.")
        val draft = success(vm).transaction
        firstCollector.cancel()
        advanceTimeBy(6_000)

        val secondCollector = subscribe(vm)
        vm.load()
        runCurrent()

        assertThat(success(vm).transaction).isEqualTo(draft)
        secondCollector.cancel()
    }

    private fun restoredHandle(handle: SavedStateHandle): SavedStateHandle {
        val key = TransactionViewModel.DRAFT_ID_KEY
        assertThat(handle.keys()).containsExactly(key)
        return SavedStateHandle(mapOf(key to handle.get<String>(key)))
    }

    @Test
    fun `create form restores UUID and text and reselects account and category by id`() = runTest {
        val anotherAccount = account.copy(id = "a2", currencyId = CurrencySymbol.USD.id)
        val anotherCategory = category.copy(id = "cat-2", name = "Books")
        every { getAccountsUseCase() } returns
            flowOf(DomainResult.Success(listOf(account, anotherAccount)))
        every { getCategoriesUseCase(any()) } returns
            flowOf(DomainResult.Success(listOf(category, anotherCategory)))
        val handle = SavedStateHandle()
        val original = createModeViewModel(handle)
        original.updateAccount(success(original).accounts.last())
        original.updateCategory(success(original).categories.last())
        original.updateComment("Книги")
        original.onAmountInputChanged("25.")
        original.updateDate(LocalDate.of(2026, 11, 23))
        original.updateTime(LocalTime.of(9, 15))

        val restored = createModeViewModel(restoredHandle(handle))

        assertThat(success(restored).transaction).isEqualTo(success(original).transaction)
    }

    @Test
    fun `edit form restores input along with the original archived account`() = runTest {
        val archived = account.copy(id = "archived", status = AccountStatus.Deleted)
        coEvery { getTransactionUseCase("t1") } returns
            DomainResult.Success(domainTransaction.copy(accountLocalId = archived.id))
        coEvery { getAccountByIdUseCase(archived.id) } returns DomainResult.Success(archived)
        val handle = SavedStateHandle()
        val original = editModeViewModel(handle = handle)
        original.updateComment("Исправление")
        original.onAmountInputChanged("5.00")

        val restored = editModeViewModel(handle = restoredHandle(handle))

        assertThat(success(restored).transaction).isEqualTo(success(original).transaction)
        assertThat(success(restored).accounts.last().archived).isTrue()
    }

    @Test
    fun `edit restores the comment without undoing a synced amount update`() = runTest {
        coEvery { getTransactionUseCase("t1") } returns DomainResult.Success(domainTransaction)
        val handle = SavedStateHandle()
        editModeViewModel(handle = handle).updateComment("")
        coEvery { getTransactionUseCase("t1") } returns
            DomainResult.Success(domainTransaction.copy(amount = BigDecimal("150")))

        val restored = editModeViewModel(handle = restoredHandle(handle))

        assertThat(success(restored).transaction.comment).isEmpty()
        assertThat(success(restored).transaction.amount).isEqualTo("150")
    }

    @Test
    fun `restored comment edit survives later sync even if it matched during restoration`() =
        runTest {
            coEvery { getTransactionUseCase("t1") } returns DomainResult.Success(domainTransaction)
            coEvery { updateUseCase(any()) } returns DomainResult.Success(Unit)
            val handle = SavedStateHandle()
            editModeViewModel(handle = handle).updateComment("Обед")
            coEvery { getTransactionUseCase("t1") } returns
                DomainResult.Success(domainTransaction.copy(comment = "Обед"))
            val restored = editModeViewModel(handle = restoredHandle(handle))
            coEvery { getTransactionUseCase("t1") } returns
                DomainResult.Success(domainTransaction.copy(comment = "Синхронизация"))

            restored.save()

            coVerify(exactly = 1) { updateUseCase(match { it.comment == "Обед" }) }
        }

    @Test
    fun `restored date edit preserves the time with seconds from the latest transaction`() = runTest {
        val originalDate = LocalDateTime.of(2024, 3, 7, 12, 34, 56).atZone(zone).toInstant()
        coEvery { getTransactionUseCase("t1") } returns
            DomainResult.Success(domainTransaction.copy(transactionDate = originalDate))
        val handle = SavedStateHandle()
        editModeViewModel(handle = handle).updateDate(LocalDate.of(2024, 3, 9))
        val syncedDate = LocalDateTime.of(2024, 3, 7, 9, 15, 23).atZone(zone).toInstant()
        coEvery { getTransactionUseCase("t1") } returns
            DomainResult.Success(domainTransaction.copy(transactionDate = syncedDate))

        val restored = editModeViewModel(handle = restoredHandle(handle))

        assertThat(success(restored).transaction.transactionDate).isEqualTo(
            LocalDateTime.of(2024, 3, 9, 9, 15, 23).atZone(zone).toInstant()
        )
    }

    @Test
    fun `confirming restored date without changing it preserves the edit after another sync`() =
        runTest {
            val originalDate = LocalDateTime.of(2024, 3, 7, 12, 34, 56).atZone(zone).toInstant()
            val selectedDate = LocalDate.of(2024, 3, 9)
            coEvery { getTransactionUseCase("t1") } returns
                DomainResult.Success(domainTransaction.copy(transactionDate = originalDate))
            coEvery { updateUseCase(any()) } returns DomainResult.Success(Unit)
            val handle = SavedStateHandle()
            editModeViewModel(handle = handle).updateDate(selectedDate)
            coEvery { getTransactionUseCase("t1") } returns DomainResult.Success(
                domainTransaction.copy(
                    transactionDate = selectedDate.atTime(12, 34, 56).atZone(zone).toInstant()
                )
            )
            val restored = editModeViewModel(handle = restoredHandle(handle))
            restored.updateDate(selectedDate)
            coEvery { getTransactionUseCase("t1") } returns DomainResult.Success(
                domainTransaction.copy(
                    transactionDate = LocalDateTime.of(2024, 3, 10, 9, 15, 23).atZone(zone).toInstant()
                )
            )

            restored.save()

            val expected = selectedDate.atTime(9, 15, 23).atZone(zone).toInstant()
            coVerify(exactly = 1) { updateUseCase(match { it.transactionDate == expected }) }
        }

    @Test
    fun `choosing the initial date again cancels the date edit`() = runTest {
        val originalDate = LocalDate.of(2024, 3, 7)
        val originalTime = originalDate.atTime(12, 34, 56).atZone(zone).toInstant()
        coEvery { getTransactionUseCase("t1") } returns
            DomainResult.Success(domainTransaction.copy(transactionDate = originalTime))
        coEvery { updateUseCase(any()) } returns DomainResult.Success(Unit)
        val vm = editModeViewModel()
        vm.updateDate(LocalDate.of(2024, 3, 9))
        vm.updateDate(originalDate)
        val syncedTime = LocalDateTime.of(2024, 3, 10, 9, 15, 23).atZone(zone).toInstant()
        coEvery { getTransactionUseCase("t1") } returns
            DomainResult.Success(domainTransaction.copy(transactionDate = syncedTime))

        vm.save()

        coVerify(exactly = 1) { updateUseCase(match { it.transactionDate == syncedTime }) }
    }

    @Test
    fun `moving a date into a daylight saving gap does not mark its time as edited`() = runTest {
        val gapTime = LocalDateTime.of(2024, 3, 31, 2, 30)
        assertThat(zone.rules.getTransition(gapTime)?.isGap).isTrue()
        val originalDate = gapTime.minusDays(1).atZone(zone).toInstant()
        coEvery { getTransactionUseCase("t1") } returns
            DomainResult.Success(domainTransaction.copy(transactionDate = originalDate))
        val handle = SavedStateHandle()
        val vm = editModeViewModel(handle = handle)

        vm.updateDate(gapTime.toLocalDate())

        val id = requireNotNull(handle.get<String>(TransactionViewModel.DRAFT_ID_KEY))
        val draft = storedDrafts[id] as FormDraft.Transaction
        assertThat(draft.date).isEqualTo(gapTime.toLocalDate())
        assertThat(draft.time).isNull()
    }

    @Test
    fun `restoring a completed create form closes it without duplicating the transaction`() = runTest {
        coEvery { createUseCase(any()) } returns DomainResult.Success(Unit)
        val handle = SavedStateHandle()
        val original = createModeViewModel(handle)
        original.onAmountInputChanged("25")
        original.save()

        val restored = createModeViewModel(restoredHandle(handle))
        val events = mutableListOf<TransactionEvent>()
        val listener = launch(UnconfinedTestDispatcher()) { restored.eventFlow.collect { events += it } }
        restored.save()

        assertThat(events).containsExactly(TransactionEvent.TransactionSaved)
        coVerify(exactly = 1) { createUseCase(any()) }
        listener.cancel()
    }

    @Test
    fun `completion is replayed to the same ViewModel after its collector is cancelled`() = runTest {
        coEvery { createUseCase(any()) } returns DomainResult.Success(Unit)
        val vm = createModeViewModel()
        val firstEvents = mutableListOf<TransactionEvent>()
        val first = launch(UnconfinedTestDispatcher()) { vm.eventFlow.collect { firstEvents += it } }
        vm.save()
        runCurrent()
        assertThat(firstEvents).containsExactly(TransactionEvent.TransactionSaved)
        first.cancel()

        val newEvents = mutableListOf<TransactionEvent>()
        val second = launch(UnconfinedTestDispatcher()) { vm.eventFlow.collect { newEvents += it } }
        runCurrent()
        assertThat(newEvents).containsExactly(TransactionEvent.TransactionSaved)
        coVerify(exactly = 1) { createUseCase(any()) }
        second.cancel()
    }

    @Test
    fun `saving a live comment edit preserves the synced amount and timestamp`() = runTest {
        coEvery { getTransactionUseCase("t1") } returns DomainResult.Success(domainTransaction)
        coEvery { updateUseCase(any()) } returns DomainResult.Success(Unit)
        val vm = editModeViewModel()
        val firstCollector = subscribe(vm)
        vm.updateComment("Книги")
        firstCollector.cancel()
        advanceTimeBy(6_000)
        val synced = domainTransaction.copy(
            amount = BigDecimal("150"),
            transactionDate = Instant.parse("2024-03-07T12:31:45Z")
        )
        coEvery { getTransactionUseCase("t1") } returns DomainResult.Success(synced)

        val secondCollector = subscribe(vm)
        vm.load()
        assertThat(success(vm).transaction.comment).isEqualTo("Книги")
        vm.save()

        coVerify(exactly = 1) {
            updateUseCase(
                match {
                    it.comment == "Книги" && it.amount == synced.amount &&
                        it.transactionDate == synced.transactionDate
                }
            )
        }
        secondCollector.cancel()
    }

    @Test
    fun `legacy currency without a selected account requires a new choice and confirmation`() = runTest {
        coEvery { getTransactionUseCase("t1") } returns DomainResult.Success(domainTransaction)
        val handle = SavedStateHandle()
        editModeViewModel(handle = handle).onAmountInputChanged("25.")
        val id = requireNotNull(handle.get<String>(TransactionViewModel.DRAFT_ID_KEY))
        val draft = storedDrafts[id] as FormDraft.Transaction
        storedDrafts[id] = draft.copy(
            accountId = null,
            currencyId = CurrencySymbol.USD.id,
            moneyCurrencyId = null
        )

        val restored = editModeViewModel(handle = restoredHandle(handle))

        assertThat(success(restored).isSaveEnabled).isFalse()
        assertThat(success(restored).transaction.accountId).isEmpty()
        restored.updateAccount(success(restored).accounts.single())
        assertThat(success(restored).currencyChangeFrom).isEmpty()
        assertThat(success(restored).isSaveEnabled).isFalse()
        restored.confirmCurrencyChange(account.currencyId)
        assertThat(success(restored).isSaveEnabled).isTrue()
    }

    @Test
    fun `reselecting the original account preserves its id when sync moves the transaction`() = runTest {
        val selected = account.copy(currencyId = CurrencySymbol.USD.id)
        every { getAccountsUseCase() } returns flowOf(DomainResult.Success(listOf(selected)))
        coEvery { getTransactionUseCase("t1") } returns DomainResult.Success(domainTransaction)
        val handle = SavedStateHandle()
        val original = editModeViewModel(handle = handle)
        original.updateAccount(success(original).accounts.single())
        original.onAmountInputChanged("25.")
        val moved = account.copy(id = "a3")
        every { getAccountsUseCase() } returns flowOf(DomainResult.Success(listOf(selected, moved)))
        coEvery { getTransactionUseCase("t1") } returns
            DomainResult.Success(domainTransaction.copy(accountLocalId = moved.id))

        val restored = editModeViewModel(handle = restoredHandle(handle))

        assertThat(success(restored).transaction.accountId).isEqualTo(selected.id)
        assertThat(success(restored).transaction.currencyId).isEqualTo(selected.currencyId)
    }

    @Test
    fun `restored creation requires confirmation after a currency change`() = runTest {
        val handle = SavedStateHandle()
        createModeViewModel(handle).onAmountInputChanged("25.")
        val changed = account.copy(currencyId = CurrencySymbol.EUR.id)
        every { getAccountsUseCase() } returns flowOf(DomainResult.Success(listOf(changed)))
        coEvery { getAccountByIdUseCase(changed.id) } returns DomainResult.Success(changed)
        coEvery { createUseCase(any()) } returns DomainResult.Success(Unit)
        val restored = createModeViewModel(restoredHandle(handle))

        restored.save()

        coVerify(exactly = 0) { createUseCase(any()) }
        assertThat(success(restored).transaction.amount).isEqualTo("25.")
        assertThat(success(restored).currencyChangeFrom).isEqualTo(account.currencyId)
        assertThat(success(restored).isSaveEnabled).isFalse()
        restored.confirmCurrencyChange(CurrencySymbol.USD.id)
        restored.save()
        coVerify(exactly = 0) { createUseCase(any()) }
        restored.confirmCurrencyChange(changed.currencyId)
        val confirmed = createModeViewModel(restoredHandle(handle))
        assertThat(success(confirmed).isSaveEnabled).isTrue()
        confirmed.save()
        coVerify(exactly = 1) {
            createUseCase(match { it.currencyId == changed.currencyId && it.amount == BigDecimal("25") })
        }
    }

    @Test
    fun `restored account selection preserves the currency of the unchanged amount`() = runTest {
        val selected = account.copy(id = "a2")
        every { getAccountsUseCase() } returns flowOf(DomainResult.Success(listOf(account, selected)))
        coEvery { getTransactionUseCase("t1") } returns DomainResult.Success(domainTransaction)
        val handle = SavedStateHandle()
        val original = editModeViewModel(handle = handle)
        original.updateAccount(success(original).accounts.last())
        val changed = selected.copy(currencyId = CurrencySymbol.EUR.id)
        every { getAccountsUseCase() } returns flowOf(DomainResult.Success(listOf(account, changed)))
        coEvery { getAccountByIdUseCase(changed.id) } returns DomainResult.Success(changed)
        coEvery { updateUseCase(any()) } returns DomainResult.Success(Unit)

        val restored = editModeViewModel(handle = restoredHandle(handle))
        restored.save()
        coVerify(exactly = 0) { updateUseCase(any()) }
        assertThat(success(restored).currencyChangeFrom).isEqualTo(selected.currencyId)
        restored.confirmCurrencyChange(changed.currencyId)
        restored.save()
        coVerify(exactly = 1) { updateUseCase(match { it.currencyId == changed.currencyId }) }
    }

    @Test
    fun `moving a transaction requires seeing its latest amount before saving`() = runTest {
        val selected = account.copy(id = "a2")
        every { getAccountsUseCase() } returns flowOf(DomainResult.Success(listOf(account, selected)))
        coEvery { getAccountByIdUseCase(selected.id) } returns DomainResult.Success(selected)
        coEvery { getTransactionUseCase("t1") } returns DomainResult.Success(domainTransaction)
        coEvery { updateUseCase(any()) } returns DomainResult.Success(Unit)
        val vm = editModeViewModel()
        vm.updateAccount(success(vm).accounts.last())
        coEvery { getTransactionUseCase("t1") } returns
            DomainResult.Success(domainTransaction.copy(amount = BigDecimal("40.00")))

        vm.save()
        coVerify(exactly = 0) { updateUseCase(any()) }
        assertThat(success(vm).transaction.amount).isEqualTo("40")
        assertThat(success(vm).transaction.accountId).isEqualTo(selected.id)
        vm.save()
        coVerify(exactly = 1) { updateUseCase(match { it.amount == BigDecimal("40.00") }) }
    }

    @Test
    fun `account selection keeps its currency even if sync moves the transaction`() = runTest {
        val selected = account.copy(id = "a2")
        coEvery { getAccountByIdUseCase(selected.id) } returns DomainResult.Success(selected)
        every { getAccountsUseCase() } returns flowOf(DomainResult.Success(listOf(account, selected)))
        coEvery { getTransactionUseCase("t1") } returns DomainResult.Success(domainTransaction)
        coEvery { updateUseCase(any()) } returns DomainResult.Success(Unit)
        val vm = editModeViewModel()
        vm.updateAccount(success(vm).accounts.last())
        coEvery { getTransactionUseCase("t1") } returns DomainResult.Success(
            domainTransaction.copy(accountLocalId = "a3", currencyId = CurrencySymbol.USD.id)
        )

        vm.save()

        coVerify(exactly = 1) {
            updateUseCase(
                match { it.accountLocalId == selected.id && it.currencyId == selected.currencyId }
            )
        }
    }

    @Test
    fun `restored chosen account uses its current currency even when sync already moved the record`() =
        runTest {
            val selected = account.copy(id = "a2", currencyId = CurrencySymbol.USD.id)
            every { getAccountsUseCase() } returns
                flowOf(DomainResult.Success(listOf(account, selected)))
            coEvery { getTransactionUseCase("t1") } returns DomainResult.Success(domainTransaction)
            coEvery { updateUseCase(any()) } returns DomainResult.Success(Unit)
            val handle = SavedStateHandle()
            val original = editModeViewModel(handle = handle)
            original.updateAccount(success(original).accounts.last())
            assertThat(success(original).currencyChangeFrom).isEqualTo(account.currencyId)
            original.confirmCurrencyChange(selected.currencyId)
            original.onAmountInputChanged("25.")
            val updatedAccount = selected.copy(currencyId = CurrencySymbol.EUR.id)
            every { getAccountsUseCase() } returns
                flowOf(DomainResult.Success(listOf(account, updatedAccount)))
            coEvery { getAccountByIdUseCase(selected.id) } returns DomainResult.Success(updatedAccount)
            coEvery { getTransactionUseCase("t1") } returns DomainResult.Success(
                domainTransaction.copy(
                    accountLocalId = selected.id,
                    currencyId = updatedAccount.currencyId
                )
            )

            val restored = editModeViewModel(handle = restoredHandle(handle))

            assertThat(success(restored).transaction.currencyId).isEqualTo(updatedAccount.currencyId)
            assertThat(success(restored).transaction.amount).isEqualTo("25.")
            restored.save()
            coVerify(exactly = 0) { updateUseCase(any()) }
            assertThat(success(restored).currencyChangeFrom).isEqualTo(selected.currencyId)
            restored.confirmCurrencyChange(updatedAccount.currencyId)
            restored.save()
            coVerify(exactly = 1) {
                updateUseCase(
                    match {
                        it.accountLocalId == selected.id && it.currencyId == updatedAccount.currencyId
                    }
                )
            }
        }

    @Test
    fun `currency changed after account selection requires a new confirmation`() = runTest {
        val selected = account.copy(id = "a2", currencyId = CurrencySymbol.USD.id)
        every { getAccountsUseCase() } returns flowOf(DomainResult.Success(listOf(account, selected)))
        coEvery { getTransactionUseCase("t1") } returns DomainResult.Success(domainTransaction)
        coEvery { updateUseCase(any()) } returns DomainResult.Success(Unit)
        val vm = editModeViewModel()
        vm.updateAccount(success(vm).accounts.last())
        vm.confirmCurrencyChange(selected.currencyId)
        vm.onAmountInputChanged("25.")
        val updatedAccount = selected.copy(currencyId = CurrencySymbol.EUR.id)
        every { getAccountsUseCase() } returns
            flowOf(DomainResult.Success(listOf(account, updatedAccount)))
        coEvery { getAccountByIdUseCase(selected.id) } returns DomainResult.Success(updatedAccount)

        vm.save()

        coVerify(exactly = 0) { updateUseCase(any()) }
        assertThat(success(vm).transaction.currencyId).isEqualTo(updatedAccount.currencyId)
        assertThat(success(vm).transaction.amount).isEqualTo("25.")
        vm.save()
        coVerify(exactly = 0) { updateUseCase(any()) }
        assertThat(success(vm).currencyChangeFrom).isEqualTo(selected.currencyId)
        vm.confirmCurrencyChange(updatedAccount.currencyId)
        vm.save()
        coVerify(exactly = 1) {
            updateUseCase(
                match { it.accountLocalId == selected.id && it.currencyId == CurrencySymbol.EUR.id }
            )
        }
    }

    @Test
    fun `amount edit checks the account even if the transaction currency is unchanged`() = runTest {
        coEvery { getTransactionUseCase("t1") } returns DomainResult.Success(domainTransaction)
        coEvery { updateUseCase(any()) } returns DomainResult.Success(Unit)
        val vm = editModeViewModel()
        vm.onAmountInputChanged("25.")
        val changed = account.copy(currencyId = CurrencySymbol.EUR.id)
        every { getAccountsUseCase() } returns flowOf(DomainResult.Success(listOf(changed)))
        coEvery { getAccountByIdUseCase(account.id) } returns DomainResult.Success(changed)

        vm.save()

        coVerify(exactly = 0) { updateUseCase(any()) }
        assertThat(success(vm).currencyChangeFrom).isEqualTo(account.currencyId)
        assertThat(success(vm).transaction.currencyId).isEqualTo(changed.currencyId)
        vm.confirmCurrencyChange(changed.currencyId)
        vm.save()
        coVerify(exactly = 1) { updateUseCase(match { it.currencyId == changed.currencyId }) }
    }

    @Test
    fun `restored comment edit retains historical currency without account selection`() = runTest {
        coEvery { getTransactionUseCase("t1") } returns DomainResult.Success(domainTransaction)
        coEvery { updateUseCase(any()) } returns DomainResult.Success(Unit)
        val handle = SavedStateHandle()
        editModeViewModel(handle = handle).updateComment("Книги")
        every { getAccountsUseCase() } returns
            flowOf(DomainResult.Success(listOf(account.copy(currencyId = CurrencySymbol.EUR.id))))

        val restored = editModeViewModel(handle = restoredHandle(handle))

        assertThat(success(restored).transaction.currencyId).isEqualTo(domainTransaction.currencyId)
        restored.save()
        coVerify(exactly = 1) {
            updateUseCase(
                match { it.currencyId == domainTransaction.currencyId && it.comment == "Книги" }
            )
        }
    }

    @Test
    fun `reload after reference conflict retries previously failed draft write`() = runTest {
        coEvery { getTransactionUseCase("t1") } returns DomainResult.Success(domainTransaction)
        coEvery { updateUseCase(any()) } returns DomainResult.Success(Unit)
        val handle = SavedStateHandle()
        val vm = editModeViewModel(handle = handle)
        vm.updateComment("Старый ввод")
        coEvery { drafts.write(any(), any()) } returns DomainResult.Failure(DomainError.Unknown(null))
        vm.updateComment("Последний ввод")
        coEvery { drafts.write(any(), any()) } answers {
            storedDrafts[firstArg()] = secondArg()
            DomainResult.Success(Unit)
        }
        val replacement = account.copy(id = "a2")
        every { getAccountsUseCase() } returns
            flowOf(DomainResult.Success(listOf(account, replacement)))
        coEvery { getTransactionUseCase("t1") } returns
            DomainResult.Success(domainTransaction.copy(accountLocalId = replacement.id))

        vm.save()

        coVerify(exactly = 0) { updateUseCase(any()) }
        val restored = editModeViewModel(handle = restoredHandle(handle))
        assertThat(success(restored).transaction.comment).isEqualTo("Последний ввод")
        assertThat(success(restored).transaction.accountId).isEqualTo(replacement.id)
    }

    @Test
    fun `account moved by sync needs a new confirmation while retaining the amount`() = runTest {
        coEvery { getTransactionUseCase("t1") } returns DomainResult.Success(domainTransaction)
        coEvery { updateUseCase(any()) } returns DomainResult.Success(Unit)
        val handle = SavedStateHandle()
        val vm = editModeViewModel(handle = handle)
        val events = mutableListOf<TransactionEvent>()
        val listener = launch(UnconfinedTestDispatcher()) { vm.eventFlow.collect { events += it } }
        vm.onAmountInputChanged("25.")
        val replacement = account.copy(id = "a2", currencyId = CurrencySymbol.USD.id)
        every { getAccountsUseCase() } returns
            flowOf(DomainResult.Success(listOf(account, replacement)))
        coEvery { getTransactionUseCase("t1") } returns DomainResult.Success(
            domainTransaction.copy(accountLocalId = replacement.id, currencyId = replacement.currencyId)
        )

        vm.save()

        coVerify(exactly = 0) { updateUseCase(any()) }
        assertThat(success(vm).transaction.accountId).isEqualTo(replacement.id)
        assertThat(success(vm).transaction.currencyId).isEqualTo(replacement.currencyId)
        assertThat(success(vm).transaction.amount).isEqualTo("25.")
        assertThat(
            events
        ).containsExactly(TransactionEvent.ShowError(R.string.error_transaction_changed))
        val draftId = requireNotNull(handle.get<String>(TransactionViewModel.DRAFT_ID_KEY))
        assertThat(storedDrafts[draftId]).isInstanceOf(FormDraft.Transaction::class.java)

        vm.save()
        coVerify(exactly = 0) { updateUseCase(any()) }
        assertThat(success(vm).currencyChangeFrom).isEqualTo(account.currencyId)
        vm.confirmCurrencyChange(replacement.currencyId)
        coEvery { getAccountByIdUseCase(replacement.id) } returns DomainResult.Success(replacement)
        vm.save()

        coVerify(exactly = 1) {
            updateUseCase(match { it.accountLocalId == replacement.id && it.amount == BigDecimal("25") })
        }
        assertThat(storedDrafts[draftId]).isEqualTo(FormDraft.Completed)
        listener.cancel()
    }

    @Test
    fun `category moved by sync to an unavailable category blocks save until a new choice`() = runTest {
        coEvery { getTransactionUseCase("t1") } returns DomainResult.Success(domainTransaction)
        coEvery { updateUseCase(any()) } returns DomainResult.Success(Unit)
        val vm = editModeViewModel()
        vm.updateComment("Книги")
        coEvery { getTransactionUseCase("t1") } returns
            DomainResult.Success(domainTransaction.copy(categoryId = "missing-category"))

        vm.save()

        coVerify(exactly = 0) { updateUseCase(any()) }
        assertThat(success(vm).isSaveEnabled).isFalse()
        assertThat(success(vm).transaction.comment).isEqualTo("Книги")
        vm.updateCategory(success(vm).categories.single())
        assertThat(success(vm).isSaveEnabled).isTrue()
        vm.save()

        coVerify(exactly = 1) {
            updateUseCase(match { it.categoryId == category.id && it.comment == "Книги" })
        }
    }

    @Test
    fun `draft keeps its input and requires a new selection if references disappear`() = runTest {
        val handle = SavedStateHandle()
        val original = createModeViewModel(handle)
        original.onAmountInputChanged("20.")
        original.updateComment("Книги")
        every { getAccountsUseCase() } returns
            flowOf(DomainResult.Success(listOf(account.copy(id = "new-account"))))
        every { getCategoriesUseCase(any()) } returns
            flowOf(DomainResult.Success(listOf(category.copy(id = "new-category"))))

        val restored = createModeViewModel(restoredHandle(handle))
        restored.save()

        assertThat(success(restored).isSaveEnabled).isFalse()
        assertThat(success(restored).transaction.amount).isEqualTo("20.")
        assertThat(success(restored).transaction.comment).isEqualTo("Книги")
        coVerify(exactly = 0) { createUseCase(any()) }

        restored.updateAccount(success(restored).accounts.single())
        restored.updateCategory(success(restored).categories.single())
        assertThat(success(restored).isSaveEnabled).isTrue()
    }

    @Test
    fun `reference updates cannot replace the loading state during save`() = runTest {
        val handle = SavedStateHandle()
        createModeViewModel(handle)
        val replacement = account.copy(id = "replacement")
        val accounts = MutableStateFlow<DomainResult<List<Account>>>(
            DomainResult.Success(listOf(replacement))
        )
        every { getAccountsUseCase() } returns accounts
        coEvery { getAccountByIdUseCase(replacement.id) } returns DomainResult.Success(replacement)
        val saving = CompletableDeferred<DomainResult<Unit>>()
        coEvery { createUseCase(any()) } coAnswers { saving.await() }
        val restored = createModeViewModel(restoredHandle(handle))
        restored.updateAccount(success(restored).accounts.single())
        restored.save()
        assertThat(restored.uiState.value).isEqualTo(TransactionUiState.Loading)

        accounts.value = DomainResult.Success(listOf(replacement.copy(name = "Updated")))
        runCurrent()

        assertThat(restored.uiState.value).isEqualTo(TransactionUiState.Loading)
        saving.complete(DomainResult.Success(Unit))
        runCurrent()
    }
}
