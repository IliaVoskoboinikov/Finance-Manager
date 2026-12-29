package soft.divan.financemanager.feature.security.impl.domain.model

import java.time.Instant

/**
 * Сколько ещё можно ошибиться с PIN.
 *
 * @property attemptsLeft Ошибок до стирания данных; `null` — стирание не предусмотрено.
 * @property lockedUntil Конец паузы L2 по системному времени.
 * @property lockedUntilElapsed Конец паузы L0/L1 по монотонным часам в миллисекундах.
 * @property storageError Не удалось сохранить восстановленную паузу.
 */
data class PinLockStatus(
    val attemptsLeft: Int? = null,
    val lockedUntil: Instant? = null,
    val lockedUntilElapsed: Long? = null,
    val storageError: Boolean = false
) {
    /** Следующая ошибка сотрёт данные. */
    val isLastAttempt: Boolean get() = attemptsLeft == 1

    companion object {
        /** Замок без активной паузы и без лимита до стирания. */
        val UNLIMITED = PinLockStatus()
    }
}

/** Итог ввода PIN на экране замка. */
sealed interface PinCheckResult {

    /** PIN верный — можно входить. */
    data object Correct : PinCheckResult

    /** PIN неверный. */
    data class Wrong(val status: PinLockStatus) : PinCheckResult

    /** Ввод запрещён до окончания паузы; PIN не проверялся. */
    data class LockedOut(val status: PinLockStatus) : PinCheckResult

    /** Не удалось сохранить или сбросить попытки UI-замка. */
    data object StorageError : PinCheckResult

    /** Попытки исчерпаны: данные стёрты, выполнен выход из аккаунта. */
    data object Wiped : PinCheckResult

    /** Ключ данных недоступен. */
    data object KeyLost : PinCheckResult
}

/** Итог удаления PIN. */
enum class DeletePinResult {
    DELETED,
    WRONG_PIN,

    /** На уровне PIN им завёрнут ключ данных: сначала нужно понизить уровень. */
    NOT_ALLOWED
}
