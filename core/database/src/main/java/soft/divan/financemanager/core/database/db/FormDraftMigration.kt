package soft.divan.financemanager.core.database.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

private const val OLD_VERSION = 10
private const val NEW_VERSION = 11
private const val MONEY_CURRENCY_VERSION = 12

internal object DraftMoneyCurrencyMigration : Migration(NEW_VERSION, MONEY_CURRENCY_VERSION) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE form_drafts ADD COLUMN moneyCurrencyId TEXT")
    }
}

internal object FormDraftMigration : Migration(OLD_VERSION, NEW_VERSION) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS form_drafts (
                id TEXT NOT NULL PRIMARY KEY,
                kind TEXT NOT NULL,
                recordId TEXT NOT NULL,
                createdAt TEXT NOT NULL,
                amount TEXT,
                text TEXT,
                currencyId TEXT,
                accountId TEXT,
                categoryId TEXT,
                date TEXT,
                time TEXT,
                transactionDate TEXT
            )
            """.trimIndent()
        )
    }
}
