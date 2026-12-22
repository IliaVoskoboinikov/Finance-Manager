package soft.divan.financemanager.core.domain.repository

import soft.divan.financemanager.core.domain.model.FormDraft
import soft.divan.financemanager.core.domain.result.DomainResult

/** Локальное хранилище черновика для одного экземпляра ViewModel. */
interface FormDraftRepository {
    /** Читает черновик по идентификатору, привязанному к записи в стеке навигации. */
    suspend fun read(id: String): DomainResult<FormDraft?>

    /** Заменяет сохранённый снимок ввода. */
    suspend fun write(id: String, draft: FormDraft): DomainResult<Unit>

    /**
     * Подтверждает изменение и заменяет черновик меткой завершения в одной транзакции.
     * Повторное подтверждение завершённой формы не вызывает [action].
     * [action] выполняет только операции, которые допускают откат.
     */
    suspend fun complete(id: String, action: suspend () -> DomainResult<Unit>): DomainResult<Unit>

    /** Убирает черновик после удаления экрана из стека. */
    fun discardOnExit(id: String)
}
