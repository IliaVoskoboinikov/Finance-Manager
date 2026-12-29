package soft.divan.financemanager.core.data.mapper

import soft.divan.financemanager.core.database.entity.FormDraftEntity
import soft.divan.financemanager.core.domain.model.FormDraft
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

internal fun FormDraft.toEntity(id: String): FormDraftEntity = when (this) {
    FormDraft.Completed -> FormDraftEntity(
        id = id,
        kind = COMPLETED,
        recordId = "",
        createdAt = Instant.EPOCH.toString(),
        amount = null,
        text = null
    )

    is FormDraft.Account -> FormDraftEntity(
        id = id,
        kind = ACCOUNT,
        recordId = recordId,
        createdAt = createdAt.toString(),
        amount = balance,
        text = name,
        currencyId = currencyId,
        moneyCurrencyId = moneyCurrencyId
    )

    is FormDraft.Transaction -> FormDraftEntity(
        id = id,
        kind = TRANSACTION,
        recordId = recordId,
        createdAt = createdAt.toString(),
        amount = amount,
        text = comment,
        currencyId = currencyId,
        accountId = accountId,
        categoryId = categoryId,
        date = date?.toString(),
        time = time?.toString(),
        transactionDate = transactionDate?.toString(),
        moneyCurrencyId = moneyCurrencyId
    )
}

internal fun FormDraftEntity.toDomain(): FormDraft = when (kind) {
    COMPLETED -> FormDraft.Completed

    ACCOUNT -> FormDraft.Account(
        recordId = recordId,
        createdAt = Instant.parse(createdAt),
        name = text,
        balance = amount,
        currencyId = currencyId,
        moneyCurrencyId = moneyCurrencyId
    )

    TRANSACTION -> FormDraft.Transaction(
        recordId = recordId,
        createdAt = Instant.parse(createdAt),
        amount = amount,
        accountId = accountId,
        categoryId = categoryId,
        currencyId = currencyId,
        date = date?.let(LocalDate::parse),
        time = time?.let(LocalTime::parse),
        comment = text,
        transactionDate = transactionDate?.let(Instant::parse),
        moneyCurrencyId = moneyCurrencyId
    )

    else -> error("Unknown form draft kind")
}

private const val ACCOUNT = "account"
private const val TRANSACTION = "transaction"
private const val COMPLETED = "completed"
