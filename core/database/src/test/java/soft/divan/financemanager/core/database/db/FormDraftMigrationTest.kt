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
            // Остальные таблицы в 10 и 11 совпадают.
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
        const val DATABASE_NAME = "form-draft-migration.db"
        const val PREVIOUS_VERSION = 10
    }
}
