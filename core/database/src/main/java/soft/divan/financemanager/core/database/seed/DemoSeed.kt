package soft.divan.financemanager.core.database.seed

import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import java.time.Clock
import java.time.temporal.ChronoUnit
import java.util.UUID

/** Только для отдельного пакета демо. Засев выполняется в транзакции создания файла Room. */
internal class DemoSeed(private val clock: Clock) : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        val today = clock.instant()
        currencies.entries.forEachIndexed { index, (code, currencyId) ->
            val accountId = id(code)
            db.execSQL("INSERT INTO currency (id, name) VALUES (?, ?)", arrayOf(currencyId, code))
            var balance = 0L
            repeat(OPERATIONS) { step ->
                val date = today.minus((OPERATIONS - 1L - step) * DAYS, ChronoUnit.DAYS).toString()
                val income = step % INTERVAL == 0
                val categories = DefaultCategories.all.filter { it.isIncome == income }
                val category = categories[(step + index) % categories.size]
                val amount = if (income) INCOME else BASE_COST + (step * FACTOR) % RANGE
                balance += if (income) amount else -amount
                db.execSQL(
                    INSERT_TRANSACTION,
                    arrayOf(
                        id("$code-$step"), accountId, if (income) "INCOME" else "EXPENSE",
                        category.id, currencyId, amount.toString(), date, date, date
                    )
                )
            }
            db.execSQL(
                INSERT_ACCOUNT,
                arrayOf(
                    accountId,
                    "Demo · $code",
                    balance.toString(),
                    currencyId,
                    today.minus((OPERATIONS - 1L) * DAYS, ChronoUnit.DAYS).toString(),
                    today.toString()
                )
            )
        }
    }

    private fun id(value: String) = UUID.nameUUIDFromBytes(value.toByteArray()).toString()

    private companion object {
        const val OPERATIONS = 90
        const val DAYS = 2L
        const val INTERVAL = 5
        const val INCOME = 500L
        const val BASE_COST = 10L
        const val FACTOR = 17L
        const val RANGE = 70L
        val currencies = mapOf(
            "RUB" to "d67bdffe-9f2d-45e4-809a-c566f537dfb7",
            "USD" to "0fbe774f-42fd-4814-b3c2-6ea659b4e595",
            "EUR" to "e17d279c-4ac8-4679-894d-5b5f5caed741"
        )
        const val INSERT_ACCOUNT =
            "INSERT INTO account (localId, name, balance, currencyId, " +
                "createdAt, updatedAt, syncStatus, status) " +
                "VALUES (?, ?, ?, ?, ?, ?, 'PENDING_CREATE', 'Active')"
        const val INSERT_TRANSACTION =
            "INSERT INTO transactions (localId, accountLocalId, type, categoryId, currencyId, amount, " +
                "transactionDate, createdAt, updatedAt, comment, syncStatus) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, '', 'PENDING_CREATE')"
    }
}
