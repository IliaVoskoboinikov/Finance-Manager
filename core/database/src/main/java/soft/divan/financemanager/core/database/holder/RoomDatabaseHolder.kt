package soft.divan.financemanager.core.database.holder

import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import soft.divan.financemanager.core.database.db.FinanceManagerDatabase
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * [DatabaseHolder] с арендами: каждая операция держит базу открытой, пока не закончится.
 *
 * ### Аренды
 * [withDatabase] увеличивает счётчик активных операций, [close] сначала перестаёт выдавать новые
 * аренды, затем ждёт, пока счётчик станет нулём, и только потом закрывает базу. Проверка «база
 * открыта» и захват аренды атомарны — закрытие не может вклиниться между ними.
 *
 * ### Вложенные вызовы
 * Аренда кладётся в контекст корутины. Вызов изнутри блока (репозиторий внутри транзакции) видит
 * её и работает с той же базой без новой аренды: иначе закрытие, ждущее внешнюю аренду,
 * отказало бы внутренней, и транзакция упала бы посередине.
 *
 * ### Поколение данных
 * [wipe] увеличивает счётчик поколения, [bindToCurrentData] кладёт в контекст корутины текущее
 * значение. Аренда для привязанной работы проверяет его в той же атомарной секции, что и «база
 * открыта», — поэтому ответ сервера, пришедший после стирания, не запишется в новую базу. Вложенный
 * вызов при живой аренде поколение не проверяет: аренда держит старую базу, а [wipe] ждёт её конца,
 * прежде чем базу закрыть и удалить, — запись уйдёт в стираемый файл.
 *
 * @param dispatcher где открывать и закрывать базу — это дисковые операции.
 */
class RoomDatabaseHolder(
    private val factory: DatabaseFactory,
    private val files: DatabaseFiles,
    private val dispatcher: CoroutineDispatcher
) : DatabaseHolder {

    /** Открытие, закрытие и стирание идут строго по очереди. */
    private val lifecycle = Mutex()

    /** Защищает связку «база доступна + счётчик аренд + поколение». */
    private val leaseLock = Any()

    /** Поколение данных; меняется только в [wipe] под [leaseLock]. */
    private var generation = 0L

    private val _state = MutableStateFlow(DatabaseState.CLOSED)
    override val state: StateFlow<DatabaseState> = _state.asStateFlow()

    /** База, доступная для новых операций; `null`, пока она закрыта или закрывается. */
    private val available = MutableStateFlow<FinanceManagerDatabase?>(null)
    private val activeLeases = MutableStateFlow(0)

    /** Открытая база; меняется только под [lifecycle]. */
    private var opened: OpenedDatabase? = null

    override suspend fun open(key: ByteArray) {
        requireOutsideLease()
        lifecycle.withLock {
            if (opened != null) {
                key.fill(0)
                Log.w(TAG, "Database is already open")
                return
            }
            val database = withContext(dispatcher) { factory.open(key) }
            opened = database
            synchronized(leaseLock) {
                available.value = database.database
                _state.value = DatabaseState.OPEN
            }
            Log.i(TAG, "Database opened")
        }
    }

    override suspend fun close() {
        requireOutsideLease()
        lifecycle.withLock { closeLocked() }
    }

    override suspend fun wipe() {
        requireOutsideLease()
        lifecycle.withLock {
            // До закрытия: привязанная работа не должна получить аренду ни у старой базы, пока та
            // закрывается, ни у новой. Идущие аренды доработают на старой — её файл удаляется
            synchronized(leaseLock) {
                generation++
                available.value = null
                if (opened != null) _state.value = DatabaseState.CLOSING
            }
            try {
                closeLocked()
            } finally {
                // Стирание не должно зависеть от того, чисто ли закрылась база
                withContext(NonCancellable + dispatcher) { files.delete() }
            }
            Log.i(TAG, "Database files deleted")
        }
    }

    override suspend fun <T> withDatabase(block: suspend (FinanceManagerDatabase) -> T): T {
        val outer = currentCoroutineContext()[DatabaseLease]
        if (outer != null && outer.holder === this && outer.active) {
            return block(outer.database)
        }
        val lease = acquire()
        return try {
            withContext(lease) { block(lease.database) }
        } finally {
            lease.active = false
            activeLeases.update { it - 1 }
        }
    }

    override suspend fun <T> bindToCurrentData(block: suspend () -> T): T {
        val outer = currentCoroutineContext()[DataGeneration]
        if (outer != null && outer.holder === this) return block()
        return captureDataGeneration().bindToCurrentData(block)
    }

    override fun captureDataGeneration(): DataGenerationGuard {
        val boundGeneration = synchronized(leaseLock) { generation }
        return object : DataGenerationGuard {
            override suspend fun <T> bindToCurrentData(block: suspend () -> T): T {
                val outer = currentCoroutineContext()[DataGeneration]
                if (outer != null && outer.holder === this@RoomDatabaseHolder) {
                    if (outer.value != boundGeneration) throw StaleDataException()
                    return block()
                }
                return withContext(DataGeneration(this@RoomDatabaseHolder, boundGeneration)) {
                    block()
                }
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun <T> observe(block: (FinanceManagerDatabase) -> Flow<T>): Flow<T> =
        available.flatMapLatest { database -> database?.let(block) ?: emptyFlow() }

    private suspend fun closeLocked() {
        val database = opened ?: return
        synchronized(leaseLock) {
            available.value = null
            _state.value = DatabaseState.CLOSING
        }
        // Закрытие доводится до конца даже при отмене вызывающего и при сбое самого close():
        // иначе база осталась бы в CLOSING навсегда, а следующее open() сочло бы её открытой
        withContext(NonCancellable) {
            activeLeases.first { it == 0 }
            try {
                withContext(dispatcher) { database.close() }
            } finally {
                opened = null
                _state.value = DatabaseState.CLOSED
            }
        }
        Log.i(TAG, "Database closed")
    }

    private suspend fun acquire(): DatabaseLease {
        val bound = currentCoroutineContext()[DataGeneration]?.takeIf { it.holder === this }
        return synchronized(leaseLock) {
            if (bound != null && bound.value != generation) throw StaleDataException()
            val database = available.value ?: throw DatabaseLockedException()
            activeLeases.update { it + 1 }
            DatabaseLease(this, database)
        }
    }

    /**
     * Закрыть базу изнутри собственной аренды нельзя: закрытие ждало бы окончания той самой
     * операции, которая его вызвала, — вечная взаимная блокировка.
     */
    private suspend fun requireOutsideLease() {
        val lease = currentCoroutineContext()[DatabaseLease]
        check(lease == null || lease.holder !== this || !lease.active) {
            "Database lifecycle cannot be changed from inside withDatabase"
        }
    }

    /** Аренда базы, доступная вложенным вызовам через контекст корутины. */
    private class DatabaseLease(
        val holder: RoomDatabaseHolder,
        val database: FinanceManagerDatabase
    ) : AbstractCoroutineContextElement(DatabaseLease) {

        /** Сброшен после окончания аренды: отцепившаяся корутина не должна ею пользоваться. */
        @Volatile
        var active: Boolean = true

        companion object Key : CoroutineContext.Key<DatabaseLease>
    }

    /** Поколение данных, к которому привязана работа ([bindToCurrentData]). */
    private class DataGeneration(
        val holder: RoomDatabaseHolder,
        val value: Long
    ) : AbstractCoroutineContextElement(DataGeneration) {

        companion object Key : CoroutineContext.Key<DataGeneration>
    }

    private companion object {
        const val TAG = "DatabaseHolder"
    }
}
