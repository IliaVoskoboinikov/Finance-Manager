package soft.divan.financemanager.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Снимок ввода в SQLCipher. Поля конкретной формы определяет [kind]. */
@Entity(tableName = "form_drafts")
@Suppress("LongParameterList")
data class FormDraftEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val recordId: String,
    val createdAt: String,
    val amount: String?,
    val text: String?,
    val currencyId: String? = null,
    val accountId: String? = null,
    val categoryId: String? = null,
    val date: String? = null,
    val time: String? = null,
    val transactionDate: String? = null,
    val moneyCurrencyId: String? = null
)
