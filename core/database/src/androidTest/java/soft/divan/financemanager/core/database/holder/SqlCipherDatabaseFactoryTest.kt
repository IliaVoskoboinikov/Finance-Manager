package soft.divan.financemanager.core.database.holder

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import soft.divan.financemanager.core.database.entity.CurrencyEntity
import soft.divan.financemanager.core.database.entity.TransactionEntity
import soft.divan.financemanager.core.database.model.SyncStatus
import java.time.Instant
import java.time.ZoneId

/**
 * Настоящий SQLCipher на устройстве: в JVM его нативная библиотека не загружается, поэтому
 * шифрование файла проверяется только здесь.
 */
@RunWith(AndroidJUnit4::class)
class SqlCipherDatabaseFactoryTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val files = DatabaseFiles(context)
    private val factory = SqlCipherDatabaseFactory(context)

    @Before
    @After
    fun clean() {
        files.delete()
    }

    @Test
    fun newDatabaseIsEncryptedAndSeeded() = runBlocking {
        val opened = factory.open(key(1))
        val categories = opened.database.categoryDao().getAll().first()
        opened.close()

        assertEquals(SEEDED_CATEGORIES, categories.size)
        assertTrue(files.exists())
        // Первые 16 байт зашифрованного файла — случайная соль, а не заголовок SQLite
        assertFalse(files.isPlaintext())
    }

    @Test
    fun sameKeyReopensTheData() = runBlocking {
        factory.open(key(1)).also { opened ->
            opened.database.currencyDao().insertCurrencies(listOf(CurrencyEntity("rub", "Рубль")))
            opened.close()
        }

        val reopened = factory.open(key(1))
        val currency = reopened.database.currencyDao().getCurrencyById("rub")
        reopened.close()

        assertNotNull(currency)
    }

    @Test
    fun wrongKeyIsRejectedOnOpen() = runBlocking {
        factory.open(key(1)).close()

        try {
            factory.open(key(2)).close()
            fail("Database opened with a wrong key")
        } catch (expected: RuntimeException) {
            Log.i(TAG, "Wrong key rejected: ${expected.javaClass.simpleName}")
        }

        // Неудачная попытка файл не портит — верный ключ по-прежнему подходит
        factory.open(key(1)).close()
    }

    @Test
    fun keyArrayIsWipedRightAfterOpening() {
        val key = key(7)

        val opened = factory.open(key)

        assertArrayEquals(ByteArray(RawKey.KEY_SIZE), key)
        opened.close()
    }

    @Test
    fun localtimeModifierUsesTheSystemZone() {
        // Выборка транзакций за период опирается на date(…, 'localtime'), а SQLite здесь свой,
        // не системный: без часового пояса модификатор вернул бы NULL или дату по UTC
        val instant = Instant.parse(LATE_EVENING_UTC)
        val expected = instant.atZone(ZoneId.systemDefault()).toLocalDate().toString()

        val opened = factory.open(key(1))
        val actual = opened.database.openHelper.readableDatabase
            .query("SELECT date('$LATE_EVENING_UTC', 'localtime')")
            .use { cursor ->
                cursor.moveToFirst()
                cursor.getString(0)
            }
        opened.close()

        Log.i(TAG, "date(localtime) in ${ZoneId.systemDefault()}: $actual")
        assertEquals(expected, actual)
    }

    @Test
    fun periodQueryFindsTransactionsOfTheLastDay() = runBlocking {
        val opened = factory.open(key(1))
        val dao = opened.database.transactionDao()
        dao.insert(transaction(date = LATE_EVENING_UTC))

        val date = Instant.parse(LATE_EVENING_UTC).atZone(ZoneId.systemDefault()).toLocalDate()
        val tomorrow = date.plusDays(1)
        val nextInstant = tomorrow.atStartOfDay(ZoneId.systemDefault()).toInstant()
        dao.insert(transaction(date = nextInstant.toString()).copy(localId = "t2"))

        val lastDay = date.toString()
        val firstDay = date.withDayOfMonth(1).toString()
        val month = dao.getByAccountAndPeriod(ACCOUNT, firstDay, lastDay).first()
        val day = dao.getByAccountAndPeriod(ACCOUNT, lastDay, lastDay).first()
        val nextDay = tomorrow.toString()
        val following = dao.getByAccountAndPeriod(ACCOUNT, nextDay, nextDay).first()
        opened.close()

        Log.i(TAG, "Period query: month=${month.size}, day=${day.size}")
        assertEquals("t1", day.single().localId)
        assertEquals("t1", month.single().localId)
        assertEquals("t2", following.single().localId)
    }

    @Test
    fun rawKeyOpeningIsFast() {
        factory.open(key(1)).close()

        val started = SystemClock.elapsedRealtime()
        val opened = factory.open(key(1))
        val elapsed = SystemClock.elapsedRealtime() - started
        opened.close()

        Log.i(TAG, "Raw key open took $elapsed ms")
        // Готовый ключ минует PBKDF2 SQLCipher: открытие — десятки миллисекунд, а не сотни
        assertTrue("Opening took $elapsed ms", elapsed < RAW_KEY_OPEN_BUDGET_MS)
    }

    @Test
    fun destructiveMigrationReseedsTheEncryptedDatabase() = runBlocking {
        // Зашифрованная база «старой» версии: данные есть, справочник пуст, user_version ниже
        // текущей, а миграции нет — Room пересоздаст таблицы деструктивным откатом
        factory.open(key(1)).also { opened ->
            opened.database.currencyDao().insertCurrencies(listOf(CurrencyEntity("rub", "Рубль")))
            opened.database.openHelper.writableDatabase.apply {
                execSQL("DELETE FROM categories")
                execSQL("PRAGMA user_version = $OLD_VERSION")
            }
            opened.close()
        }

        val reopened = factory.open(key(1))
        val categories = reopened.database.categoryDao().getAll().first()
        val currency = reopened.database.currencyDao().getCurrencyById("rub")
        reopened.close()

        assertEquals(SEEDED_CATEGORIES, categories.size)
        // Откат стёр прежние строки — значит, сработал именно он, а не обычное открытие
        assertNull(currency)
        assertFalse(files.isPlaintext())
    }

    private fun key(seed: Int) = ByteArray(RawKey.KEY_SIZE) { (it * seed + seed).toByte() }

    private fun transaction(date: String) = TransactionEntity(
        localId = "t1",
        serverId = null,
        accountLocalId = ACCOUNT,
        type = "EXPENSE",
        targetAccountLocalId = null,
        categoryId = "c1",
        currencyId = "RUB",
        amount = "2",
        transactionDate = date,
        comment = "",
        createdAt = date,
        updatedAt = date,
        syncStatus = SyncStatus.SYNCED
    )

    private companion object {
        const val TAG = "SqlCipherTest"
        const val SEEDED_CATEGORIES = 24

        /** Версия схемы ниже текущей, до которой нет миграции. */
        const val OLD_VERSION = 3
        const val RAW_KEY_OPEN_BUDGET_MS = 1_000L

        /** Формат `TimeMapper.toApi`; в поясах восточнее UTC это уже следующий день. */
        const val LATE_EVENING_UTC = "2026-09-23T22:30:00Z"
        const val ACCOUNT = "a1"
    }
}
