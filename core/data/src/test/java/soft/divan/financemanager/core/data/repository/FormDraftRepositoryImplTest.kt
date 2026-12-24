package soft.divan.financemanager.core.data.repository

import androidx.room.Room
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.StandardTestDispatcher
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import soft.divan.financemanager.core.data.testing.OpenDatabaseHolder
import soft.divan.financemanager.core.data.transaction.impl.RoomTransactionRunner
import soft.divan.financemanager.core.data.util.coroutine.AppCoroutineContext
import soft.divan.financemanager.core.database.db.FinanceManagerDatabase
import soft.divan.financemanager.core.database.entity.CurrencyEntity
import soft.divan.financemanager.core.database.holder.DatabaseHolder
import soft.divan.financemanager.core.database.holder.DatabaseFiles
import soft.divan.financemanager.core.database.holder.DatabaseLockedException
import soft.divan.financemanager.core.database.holder.DatabaseState
import soft.divan.financemanager.core.database.holder.OpenedDatabase
import soft.divan.financemanager.core.database.holder.RoomDatabaseHolder
import soft.divan.financemanager.core.domain.error.DomainError
import soft.divan.financemanager.core.domain.model.FormDraft
import soft.divan.financemanager.core.domain.repository.LocalDataAccessRepository
import soft.divan.financemanager.core.domain.result.DomainResult
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlin.coroutines.EmptyCoroutineContext

@RunWith(RobolectricTestRunner::class)
class FormDraftRepositoryImplTest {

    private lateinit var db: FinanceManagerDatabase
    private val scheduled = mutableListOf<suspend () -> Unit>()
    private val generation = MutableStateFlow(0L)
    private val localData = mockk<LocalDataAccessRepository> {
        every { generation } returns this@FormDraftRepositoryImplTest.generation
    }

    private val currency = CurrencyEntity("rub", "Рубль")
    private val draft = FormDraft.Transaction(
        recordId = "transaction",
        createdAt = Instant.parse("2026-11-24T10:30:45.123Z"),
        amount = "20.",
        accountId = "cash",
        categoryId = "books",
        currencyId = "rub",
        moneyCurrencyId = "usd",
        date = LocalDate.of(2026, 11, 24),
        time = LocalTime.of(10, 30, 45),
        comment = "Книга"
    )

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            FinanceManagerDatabase::class.java
        ).build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `a fresh repository restores the latest raw input for the same draft id`() = runTest {
        val firstEditor = repository()
        val latest = draft.copy(amount = "35.0", comment = "Две книги")
        assertThat(firstEditor.write("entry", draft)).isEqualTo(DomainResult.Success(Unit))
        assertThat(firstEditor.write("entry", latest)).isEqualTo(DomainResult.Success(Unit))

        assertThat(repository().read("entry")).isEqualTo(DomainResult.Success(latest))
        assertThat(repository().read("other-entry")).isEqualTo(DomainResult.Success(null))
    }

    @Test
    fun `failed save rolls back the edit and preserves the draft for retry`() = runTest {
        val drafts = repository()
        drafts.write("entry", draft)

        val failed = drafts.complete("entry") {
            db.currencyDao().insertCurrencies(listOf(currency))
            DomainResult.Failure(DomainError.NoData)
        }

        assertThat(failed).isEqualTo(DomainResult.Failure(DomainError.NoData))
        assertThat(db.currencyDao().getCurrencyById(currency.id)).isNull()
        assertThat(drafts.read("entry")).isEqualTo(DomainResult.Success(draft))

        val retried = drafts.complete("entry") {
            db.currencyDao().insertCurrencies(listOf(currency))
            DomainResult.Success(Unit)
        }

        assertThat(retried).isEqualTo(DomainResult.Success(Unit))
        assertThat(db.currencyDao().getCurrencyById(currency.id)).isEqualTo(currency)
        assertThat(drafts.read("entry")).isEqualTo(DomainResult.Success(FormDraft.Completed))
    }

    @Test
    fun `closing a form removes its draft while leaving other entries available`() = runTest {
        val drafts = repository()
        drafts.write("closed", draft)
        drafts.write("other", draft)

        drafts.discardOnExit("closed")
        scheduled.single().invoke()

        assertThat(drafts.read("closed")).isEqualTo(DomainResult.Success(null))
        assertThat(drafts.read("other")).isEqualTo(DomainResult.Success(draft))
    }

    @Test
    fun `completed form is restored without reexecuting its action or restoring input`() = runTest {
        val drafts = repository()
        drafts.write("entry", draft)
        drafts.complete("entry") { DomainResult.Success(Unit) }
        val restored = repository()

        assertThat(restored.read("entry")).isEqualTo(DomainResult.Success(FormDraft.Completed))
        assertThat(db.formDraftDao().find("entry")?.text).isNull()
        assertThat(restored.write("entry", draft)).isEqualTo(
            DomainResult.Failure(DomainError.OperationNotAllowed)
        )
        assertThat(restored.complete("entry") { error("Form was already completed") })
            .isEqualTo(DomainResult.Success(Unit))
        restored.discardOnExit("entry")
        scheduled.single().invoke()
        assertThat(restored.read("entry")).isEqualTo(DomainResult.Success(FormDraft.Completed))
    }

    @Test
    fun `failure to mark a completed draft rolls back the underlying save`() = runTest {
        val drafts = repository()
        drafts.write("entry", draft)
        db.openHelper.writableDatabase.execSQL(
            """
            CREATE TRIGGER reject_draft_complete BEFORE UPDATE ON form_drafts
            WHEN NEW.kind = 'completed'
            BEGIN
                SELECT RAISE(ABORT, 'draft complete failed');
            END
            """.trimIndent()
        )

        val result = drafts.complete("entry") {
            db.currencyDao().insertCurrencies(listOf(currency))
            DomainResult.Success(Unit)
        }

        assertThat(result).isInstanceOf(DomainResult.Failure::class.java)
        assertThat(db.currencyDao().getCurrencyById(currency.id)).isNull()
        assertThat(drafts.read("entry")).isEqualTo(DomainResult.Success(draft))
    }

    @Test
    fun `a form opened before wiping cannot write into the next generation`() = runTest {
        val oldEditor = repository()
        generation.value++

        assertThat(oldEditor.write("entry", draft)).isEqualTo(DomainResult.Failure(DomainError.NoData))
        assertThat(repository().read("entry")).isEqualTo(DomainResult.Success(null))
    }

    @Test
    fun `a form opened during vault wipe cannot carry old database input into the fresh database`() =
        runTest {
            val context = RuntimeEnvironment.getApplication()
            val holder = RoomDatabaseHolder(
                factory = {
                    OpenedDatabase(
                        Room.inMemoryDatabaseBuilder(context, FinanceManagerDatabase::class.java)
                            .build()
                    )
                },
                files = DatabaseFiles(context),
                dispatcher = StandardTestDispatcher(testScheduler)
            )
            try {
                holder.open(ByteArray(32))
                generation.value++
                val editor = repository(holder)
                assertThat(editor.write("entry", draft)).isEqualTo(DomainResult.Success(Unit))
                assertThat(editor.read("entry")).isEqualTo(DomainResult.Success(draft))

                holder.wipe()
                holder.open(ByteArray(32))

                assertThat(editor.write("entry", draft)).isEqualTo(
                    DomainResult.Failure(DomainError.NoData)
                )
                assertThat(repository(holder).read("entry")).isEqualTo(DomainResult.Success(null))
            } finally {
                holder.close()
            }
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `write and discard retry if the PIN closes the database before the lease`() = runTest {
        val holder = PinLockingHolder(db)
        val drafts = repository(holder)
        val write = async { drafts.write("entry", draft) }
        runCurrent()
        assertThat(write.isCompleted).isFalse()

        holder.unlock()

        assertThat(write.await()).isEqualTo(DomainResult.Success(Unit))
        assertThat(drafts.read("entry")).isEqualTo(DomainResult.Success(draft))

        holder.lockOnNextLease = true
        drafts.discardOnExit("entry")
        val discard = async { scheduled.single().invoke() }
        runCurrent()
        assertThat(discard.isCompleted).isFalse()

        holder.unlock()
        discard.await()
        assertThat(drafts.read("entry")).isEqualTo(DomainResult.Success(null))
    }

    private fun repository(holder: DatabaseHolder = OpenDatabaseHolder(db)): FormDraftRepositoryImpl {
        val appContext = object : AppCoroutineContext {
            override fun launch(block: suspend CoroutineScope.() -> Unit) {
                scheduled.add { CoroutineScope(EmptyCoroutineContext).block() }
            }

            override suspend fun launchSync(block: suspend () -> Unit) = block()
        }
        val transactions = RoomTransactionRunner(holder, appContext)
        return FormDraftRepositoryImpl(holder, transactions, appContext, localData)
    }

    private class PinLockingHolder(
        private val db: FinanceManagerDatabase
    ) : DatabaseHolder by OpenDatabaseHolder(db) {
        override val state = MutableStateFlow(DatabaseState.OPEN)
        var lockOnNextLease = true

        fun unlock() {
            lockOnNextLease = false
            state.value = DatabaseState.OPEN
        }

        override suspend fun <T> withDatabase(block: suspend (FinanceManagerDatabase) -> T): T {
            if (lockOnNextLease) state.value = DatabaseState.CLOSED
            if (state.value != DatabaseState.OPEN) throw DatabaseLockedException()
            return block(db)
        }
    }
}
