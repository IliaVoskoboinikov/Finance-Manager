package soft.divan.financemanager.feature.security.impl.domain.repository

import kotlinx.coroutines.flow.Flow
import soft.divan.financemanager.feature.security.impl.domain.model.PinCheckResult
import soft.divan.financemanager.feature.security.impl.domain.model.PinLockStatus

interface SecurityRepository {
    fun savePin(pin: String)
    fun verifyPin(pin: String): Boolean

    /** Проверка PIN замка интерфейса с сохранением попыток и пауз. */
    fun unlockUiWithPin(pin: String): PinCheckResult

    /** Текущая пауза замка интерфейса. */
    fun uiPinLockStatus(): PinLockStatus

    /** Сброс попыток замка интерфейса после успешной биометрии; `false` при ошибке записи. */
    fun resetUiPinAttempts(): Boolean
    fun isPinSet(): Boolean

    /** Задан ли PIN — с обновлениями. */
    fun observePinSet(): Flow<Boolean>
    fun deletePin()
}
