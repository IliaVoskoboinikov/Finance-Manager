package soft.divan.financemanager.core.data.source.impl

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import soft.divan.financemanager.core.data.testing.OpenDatabaseHolder
import soft.divan.financemanager.core.data.testing.mockDatabase
import soft.divan.financemanager.core.database.dao.TransactionDao
import soft.divan.financemanager.core.database.entity.TransactionEntity
import soft.divan.financemanager.core.database.model.SyncStatus

class TransactionLocalDataSourceImplTest {

    private val dao = mockk<TransactionDao>(relaxUnitFun = true)
    private val dataSource =
        TransactionLocalDataSourceImpl(OpenDatabaseHolder(mockDatabase(transactionDao = dao)))

    private val entity = TransactionEntity(
        localId = "local-t1",
        serverId = "server-t1",
        accountLocalId = "local-a1",
        type = "EXPENSE",
        targetAccountLocalId = null,
        categoryId = "cat-1",
        currencyId = "rub-id",
        amount = "42.42",
        transactionDate = "2024-01-15T10:00:00Z",
        comment = "lunch",
        createdAt = "2024-01-01T00:00:00Z",
        updatedAt = "2024-01-01T00:00:00Z",
        syncStatus = SyncStatus.SYNCED
    )

    @Test
    fun `insert delegates to dao`() = runTest {
        dataSource.insert(entity)

        coVerify(exactly = 1) { dao.insert(entity) }
    }

    @Test
    fun `getByAccountAndPeriod delegates to dao`() = runTest {
        val flow = flowOf(listOf(entity))
        every {
            dao.getByAccountAndPeriod("local-a1", "2024-01-01", "2024-01-31")
        } returns flow

        assertThat(
            dataSource.getByAccountAndPeriod("local-a1", "2024-01-01", "2024-01-31")
        ).isSameAs(flow)
    }

    @Test
    fun `getByLocalId delegates to dao`() = runTest {
        coEvery { dao.getByLocalId("local-t1") } returns entity

        assertThat(dataSource.getByLocalId("local-t1")).isEqualTo(entity)
    }

    @Test
    fun `getByServerId delegates to dao`() = runTest {
        coEvery { dao.getByServerId("server-t1") } returns entity

        assertThat(dataSource.getByServerId("server-t1")).isEqualTo(entity)
    }

    @Test
    fun `getBySyncIds delegates to dao`() = runTest {
        coEvery { dao.getBySyncIds(listOf("server-t1")) } returns listOf(entity)

        assertThat(dataSource.getBySyncIds(listOf("server-t1"))).containsExactly(entity)
    }

    @Test
    fun `getBySyncIds splits a long id list to stay under the sqlite variable limit`() = runTest {
        val ids = (1..1_000).map { "server-$it" }
        val chunkSizes = mutableListOf<Int>()
        coEvery { dao.getBySyncIds(any()) } answers {
            val chunk = firstArg<List<String>>()
            chunkSizes += chunk.size
            chunk.map { entity.copy(serverId = it) }
        }

        val result = dataSource.getBySyncIds(ids)

        // Запрос тратит две переменные на id: на API 26–30 лимит SQLite — 999 переменных
        assertThat(chunkSizes).allSatisfy { assertThat(it * 2).isLessThan(999) }
        assertThat(result.map { it.serverId }).containsExactlyElementsOf(ids)
    }

    @Test
    fun `getBySyncIds does not query the dao for an empty list`() = runTest {
        assertThat(dataSource.getBySyncIds(emptyList())).isEmpty()

        coVerify(exactly = 0) { dao.getBySyncIds(any()) }
    }

    @Test
    fun `getByAccountId delegates to dao`() = runTest {
        coEvery { dao.getByAccountId("local-a1") } returns listOf(entity)

        assertThat(dataSource.getByAccountId("local-a1")).containsExactly(entity)
    }

    @Test
    fun `hasTransactions returns the dao result for each account without loading rows`() = runTest {
        coEvery { dao.hasTransactions("local-a1") } returns true
        coEvery { dao.hasTransactions("local-a2") } returns false

        assertThat(dataSource.hasTransactions("local-a1")).isTrue()
        assertThat(dataSource.hasTransactions("local-a2")).isFalse()

        coVerify(exactly = 1) { dao.hasTransactions("local-a1") }
        coVerify(exactly = 1) { dao.hasTransactions("local-a2") }
        coVerify(exactly = 0) { dao.getByAccountId(any()) }
    }

    @Test
    fun `hasTransactions propagates dao failure without loading rows`() = runTest {
        val boom = IllegalStateException("db")
        coEvery { dao.hasTransactions("local-a1") } throws boom

        val result = runCatching { dataSource.hasTransactions("local-a1") }

        assertThat(result.exceptionOrNull()).isSameAs(boom)
        coVerify(exactly = 0) { dao.getByAccountId(any()) }
    }

    @Test
    fun `getPendingSync delegates to dao`() = runTest {
        coEvery { dao.getPendingSync() } returns listOf(entity)

        assertThat(dataSource.getPendingSync()).containsExactly(entity)
    }

    @Test
    fun `update delegates to dao`() = runTest {
        dataSource.update(entity)

        coVerify(exactly = 1) { dao.update(entity) }
    }

    @Test
    fun `delete delegates to dao`() = runTest {
        dataSource.delete("local-t1")

        coVerify(exactly = 1) { dao.delete("local-t1") }
    }

    @Test
    fun `deleteAll delegates to dao`() = runTest {
        dataSource.deleteAll()

        coVerify(exactly = 1) { dao.deleteAll() }
    }
}
