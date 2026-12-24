package soft.divan.financemanager.feature.security.impl.data.sourse

import kotlinx.coroutines.flow.Flow
import soft.divan.financemanager.core.security.keyset.PinAttempts

interface SecurityLocalDataSource {
    fun savePin(pin: String)
    fun getPin(): String?
    fun isPinSet(): Boolean

    /** Сохранённые попытки PIN замка интерфейса. */
    fun readPinAttempts(): PinAttempts

    /** Синхронно сохраняет попытки до проверки PIN; `false` при ошибке записи. */
    fun writePinAttempts(attempts: PinAttempts): Boolean

    /** Задан ли PIN — с обновлениями: PIN создаётся на одном экране, а виден на другом. */
    fun observePinSet(): Flow<Boolean>
    fun deletePin()
}
