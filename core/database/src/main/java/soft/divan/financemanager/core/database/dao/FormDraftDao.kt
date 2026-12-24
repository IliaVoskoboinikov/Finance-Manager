package soft.divan.financemanager.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import soft.divan.financemanager.core.database.entity.FormDraftEntity

/** Локальные черновики счетов и операций. */
@Dao
interface FormDraftDao {
    /** Читает черновик одной формы. */
    @Query("SELECT * FROM form_drafts WHERE id = :id")
    suspend fun find(id: String): FormDraftEntity?

    /** Записывает последний снимок полей формы. */
    @Upsert
    suspend fun upsert(draft: FormDraftEntity)

    /** Убирает отменённый ввод. Метка завершения нужна для восстановления старого стека. */
    @Query("DELETE FROM form_drafts WHERE id = :id AND kind != 'completed'")
    suspend fun delete(id: String)
}
