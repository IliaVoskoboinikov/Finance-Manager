package soft.divan.financemanager.feature.transaction.impl.precenter.viewModel

import androidx.lifecycle.SavedStateHandle
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import soft.divan.financemanager.core.domain.model.CurrencySymbol
import soft.divan.financemanager.core.domain.model.FormDraft
import soft.divan.financemanager.core.domain.result.DomainResult
import java.math.BigDecimal

class TransactionViewModelDraftCurrencyTest : TransactionViewModelTestFixture() {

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
    fun `moving and editing an amount requires a second save after sync changes the amount`() =
        runTest {
            val selected = account.copy(id = "a2")
            every { getAccountsUseCase() } returns
                flowOf(DomainResult.Success(listOf(account, selected)))
            coEvery { getAccountByIdUseCase(selected.id) } returns DomainResult.Success(selected)
            coEvery { getTransactionUseCase("t1") } returns DomainResult.Success(domainTransaction)
            coEvery { updateUseCase(any()) } returns DomainResult.Success(Unit)
            val vm = editModeViewModel()
            vm.updateAccount(success(vm).accounts.last())
            vm.onAmountInputChanged("120")
            val synced = domainTransaction.copy(amount = BigDecimal("150"))
            coEvery { getTransactionUseCase("t1") } returns DomainResult.Success(synced)

            vm.save()
            coVerify(exactly = 0) { updateUseCase(any()) }
            assertThat(success(vm).transaction.amount).isEqualTo("120")
            assertThat(success(vm).transaction.accountId).isEqualTo(selected.id)
            vm.save()
            coVerify(exactly = 1) {
                updateUseCase(
                    match { it.amount == BigDecimal("120") && it.accountLocalId == selected.id }
                )
            }
        }

    @Test
    fun `legacy account selection requires currency confirmation even without an amount edit`() =
        runTest {
            val selected = account.copy(id = "a2", currencyId = CurrencySymbol.USD.id)
            every { getAccountsUseCase() } returns
                flowOf(DomainResult.Success(listOf(account, selected)))
            coEvery { getAccountByIdUseCase(selected.id) } returns DomainResult.Success(selected)
            coEvery { getTransactionUseCase("t1") } returns DomainResult.Success(domainTransaction)
            coEvery { updateUseCase(any()) } returns DomainResult.Success(Unit)
            val handle = SavedStateHandle()
            val original = editModeViewModel(handle = handle)
            original.updateAccount(success(original).accounts.last())
            val id = requireNotNull(handle.get<String>(TransactionViewModel.DRAFT_ID_KEY))
            val draft = storedDrafts[id] as FormDraft.Transaction
            assertThat(draft.amount).isNull()
            storedDrafts[id] = draft.copy(moneyCurrencyId = null)

            val restored = editModeViewModel(handle = restoredHandle(handle))
            assertThat(success(restored).currencyChangeFrom).isEmpty()
            assertThat(success(restored).isSaveEnabled).isFalse()
            restored.save()
            coVerify(exactly = 0) { updateUseCase(any()) }
            restored.confirmCurrencyChange(selected.currencyId)
            restored.save()
            coVerify(exactly = 1) {
                updateUseCase(
                    match {
                        it.currencyId == selected.currencyId && it.amount == domainTransaction.amount
                    }
                )
            }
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
}
