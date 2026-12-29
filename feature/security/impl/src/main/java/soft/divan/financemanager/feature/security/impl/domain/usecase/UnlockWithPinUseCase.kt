package soft.divan.financemanager.feature.security.impl.domain.usecase

import soft.divan.financemanager.feature.security.impl.domain.model.PinCheckResult

/**
 * Проверка PIN на экране замка.
 *
 * На уровне PIN проверка — это разворачивание ключа данных с учётом попыток (паузы, стирание на
 * десятой ошибке); ниже — сверка с хешем с растущими паузами до одного часа.
 */
interface UnlockWithPinUseCase {
    suspend operator fun invoke(pin: String): PinCheckResult

    /** Сбрасывает попытки UI-замка после успешной биометрии; `false` при ошибке записи. */
    suspend fun resetUiPinAttempts(): Boolean
}
