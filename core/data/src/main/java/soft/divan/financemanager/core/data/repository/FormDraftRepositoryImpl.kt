package soft.divan.financemanager.core.data.repository

import android.util.Log
import dagger.hilt.android.scopes.ViewModelScoped
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import soft.divan.financemanager.core.data.mapper.toDomain
import soft.divan.financemanager.core.data.mapper.toEntity
import soft.divan.financemanager.core.data.transaction.TransactionRunner
import soft.divan.financemanager.core.data.transaction.rollbackOnError
import soft.divan.financemanager.core.data.util.coroutine.AppCoroutineContext
import soft.divan.financemanager.core.database.dao.FormDraftDao
import soft.divan.financemanager.core.database.holder.DatabaseHolder
import soft.divan.financemanager.core.database.holder.DatabaseLockedException
import soft.divan.financemanager.core.database.holder.DatabaseState
import soft.divan.financemanager.core.database.holder.StaleDataException
import soft.divan.financemanager.core.domain.error.DomainError
import soft.divan.financemanager.core.domain.model.FormDraft
import soft.divan.financemanager.core.domain.repository.FormDraftRepository
import soft.divan.financemanager.core.domain.repository.LocalDataAccessRepository
import soft.divan.financemanager.core.domain.result.DomainResult
import soft.divan.financemanager.core.domain.result.onFailure
import javax.inject.Inject

/** Хранилище формы, привязанное к поколению локальных данных при её открытии. */
@ViewModelScoped
class FormDraftRepositoryImpl @Inject constructor(
    private val holder: DatabaseHolder,
    private val transactions: TransactionRunner,
    private val appScope: AppCoroutineContext,
    localData: LocalDataAccessRepository
) : FormDraftRepository {

    private val generation = localData.generation
    private val openedGeneration = generation.value
    private val dataGeneration = holder.captureDataGeneration()
    private val writes = Mutex()

    override suspend fun read(id: String): DomainResult<FormDraft?> = withDraftDao {
        DomainResult.Success(find(id)?.toDomain())
    }

    override suspend fun write(id: String, draft: FormDraft): DomainResult<Unit> = writes.withLock {
        withDraftDao(waitForUnlock = true) {
            transactions.runInTransaction {
                if (find(id)?.toDomain() == FormDraft.Completed) {
                    DomainResult.Failure(DomainError.OperationNotAllowed)
                } else {
                    DomainResult.Success(upsert(draft.toEntity(id)))
                }
            }
        }
    }

    override suspend fun complete(
        id: String,
        action: suspend () -> DomainResult<Unit>
    ): DomainResult<Unit> = writes.withLock {
        withDraftDao {
            transactions.runInTransaction {
                if (find(id)?.toDomain() != FormDraft.Completed) {
                    action().rollbackOnError()
                    upsert(FormDraft.Completed.toEntity(id))
                }
                DomainResult.Success(Unit)
            }
        }
    }

    override fun discardOnExit(id: String) {
        // ViewModel уже закрыта. Удаление должно пережить её скоуп.
        appScope.launch {
            writes.withLock {
                withDraftDao(waitForUnlock = true) { DomainResult.Success(delete(id)) }
                    .onFailure {
                        if (it is DomainError.Unknown) Log.w(TAG, "Form draft cleanup failed")
                    }
            }
        }
    }

    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    private suspend fun <T> withDraftDao(
        waitForUnlock: Boolean = false,
        action: suspend FormDraftDao.() -> DomainResult<T>
    ): DomainResult<T> {
        while (generation.value == openedGeneration) {
            val result = try {
                dataGeneration.bindToCurrentData {
                    holder.withDatabase { db ->
                        // Стирание ждёт окончания аренды. Новая база уже будет другого поколения.
                        if (generation.value == openedGeneration) {
                            db.formDraftDao().action()
                        } else {
                            DomainResult.Failure(DomainError.NoData)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: DatabaseLockedException) {
                if (waitForUnlock) null else DomainResult.Failure(DomainError.OperationNotAllowed)
            } catch (_: StaleDataException) {
                DomainResult.Failure(DomainError.NoData)
            } catch (_: Exception) {
                // Исключения SQL могут содержать значения черновика.
                DomainResult.Failure(DomainError.Unknown(null))
            }
            if (result != null) return result
            awaitOpenOrWipe()
        }
        return DomainResult.Failure(DomainError.NoData)
    }

    private suspend fun awaitOpenOrWipe() {
        combine(holder.state, generation) { state, currentGeneration ->
            state == DatabaseState.OPEN || currentGeneration != openedGeneration
        }.first { it }
    }

    private companion object {
        const val TAG = "FormDraftRepository"
    }
}
