package soft.divan.financemanager.core.data.source

import kotlinx.coroutines.flow.Flow
import soft.divan.financemanager.core.database.entity.TransactionEntity

@Suppress("TooManyFunctions") // Проверка наличия операций и загрузка списка требуют разных запросов
interface TransactionLocalDataSource {
    suspend fun insert(transaction: TransactionEntity)
    fun getByAccountAndPeriod(
        accountId: String,
        startDate: String,
        endDate: String
    ): Flow<List<TransactionEntity>>
    suspend fun getByLocalId(localId: String): TransactionEntity?
    suspend fun getByServerId(id: String): TransactionEntity?

    /** Локальные записи, соответствующие серверным [ids] — включая ещё не подтверждённые. */
    suspend fun getBySyncIds(ids: List<String>): List<TransactionEntity>

    suspend fun getByAccountId(accountId: String): List<TransactionEntity>

    /**
     * Проверяет, есть ли у счёта [accountId] операции, требующие архивации счёта.
     * Операции в `PENDING_DELETE` тоже учитываются, так как сервер мог ещё не удалить их.
     */
    suspend fun hasTransactions(accountId: String): Boolean

    suspend fun getPendingSync(): List<TransactionEntity>
    suspend fun update(transaction: TransactionEntity)
    suspend fun delete(localId: String)
    suspend fun deleteAll()
}
