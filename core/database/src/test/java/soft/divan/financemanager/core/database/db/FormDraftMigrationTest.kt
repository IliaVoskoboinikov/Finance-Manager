package soft.divan.financemanager.core.database.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import soft.divan.financemanager.core.database.entity.CurrencyEntity

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FormDraftMigrationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun clean() {
        context.deleteDatabase(DATABASE_NAME)
    }

    @Test
    fun `migration creates draft table and preserves existing rows`() = runTest {
        val currency = CurrencyEntity("rub", "Рубль")
        withDatabase { db ->
            db.currencyDao().insertCurrencies(listOf(currency))
            // Остальные таблицы в 10 и 12 совпадают.
            db.openHelper.writableDatabase.apply {
                execSQL("DROP TABLE IF EXISTS form_drafts")
                version = PREVIOUS_VERSION
            }
        }

        withDatabase { db ->
            assertThat(db.currencyDao().getCurrencyById("rub")).isEqualTo(currency)
            db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM form_drafts").use { cursor ->
                assertThat(cursor.moveToFirst()).isTrue()
                assertThat(cursor.getInt(0)).isZero()
            }
        }
    }

    @Test
    fun `migration keeps legacy input and completion markers`() = runTest {
        withDatabase { db ->
            db.openHelper.writableDatabase.apply {
                execSQL("DROP TABLE form_drafts")
                FormDraftMigration.migrate(this)
                execSQL(
                    "INSERT INTO form_drafts (id, kind, recordId, createdAt, amount) " +
                        "VALUES ('draft', 'account', 'a', '2024-01-01T00:00:00Z', '25.')"
                )
                execSQL(
                    "INSERT INTO form_drafts (id, kind, recordId, createdAt) " +
                        "VALUES ('done', 'completed', '', '1970-01-01T00:00:00Z')"
                )
                version = DRAFT_VERSION
            }
        }

        withDatabase { db ->
            val draft = requireNotNull(db.formDraftDao().find("draft"))
            assertThat(draft.amount).isEqualTo("25.")
            assertThat(draft.moneyCurrencyId).isNull()
            assertThat(db.formDraftDao().find("done")?.kind).isEqualTo("completed")
        }
    }

    private suspend fun withDatabase(block: suspend (FinanceManagerDatabase) -> Unit) {
        val db = Room.databaseBuilder(context, FinanceManagerDatabase::class.java, DATABASE_NAME)
            .withAppDefaults()
            .build()
        try {
            block(db)
        } finally {
            db.close()
        }
    }

    private companion object {
        const val DRAFT_VERSION = 11
        const val DATABASE_NAME = "form-draft-migration.db"
        const val PREVIOUS_VERSION = 10
    }
}
