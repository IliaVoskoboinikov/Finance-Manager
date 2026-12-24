package soft.divan.financemanager.core.domain.model

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/**
 * Ввод в форме до подтверждения. Денежные поля хранятся как введённый текст.
 * При редактировании `null` означает, что поле берётся из актуальной записи.
 */
sealed interface FormDraft {
    /** Форма уже подтверждена или удалена. При восстановлении её нужно закрыть. */
    data object Completed : FormDraft

    /** Черновик создания или редактирования счёта. */
    data class Account(
        val recordId: String,
        val createdAt: Instant,
        val name: String?,
        val balance: String?,
        val currencyId: String?,
        val moneyCurrencyId: String? = null
    ) : FormDraft

    /** Черновик операции. Значения справочников восстанавливаются по идентификаторам. */
    @Suppress("LongParameterList")
    data class Transaction(
        val recordId: String,
        val createdAt: Instant,
        val amount: String?,
        val accountId: String?,
        val categoryId: String?,
        val currencyId: String?,
        val date: LocalDate?,
        val time: LocalTime?,
        val comment: String?,
        val transactionDate: Instant? = null,
        val moneyCurrencyId: String? = null
    ) : FormDraft
}
