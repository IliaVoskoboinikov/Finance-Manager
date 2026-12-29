package soft.divan.financemanager.core.security.keyset

import java.time.Clock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject

/**
 * Сколько неверных PIN можно ввести на уровне [KeyLevel.PIN] и что за это бывает.
 *
 * Первые [FREE_FAILURES] ошибок — без штрафа (опечатки случаются). Дальше каждая ошибка
 * включает паузу из [LOCKOUTS], а [MAX_FAILURES]-я — стирание данных.
 *
 * ### Перевод часов
 * Пауза отсчитывается по [MonotonicClock], а не по часам системы, поэтому её не сокращает и не
 * продлевает перевод часов ни назад, ни вперёд. Часы системы ([clock]) нужны только, чтобы
 * сообщить экрану L2 момент окончания паузы. UI-замок L0/L1 использует [lockedUntilElapsed].
 *
 * Перезагрузка определяется по номеру загрузки, для старых записей — по уменьшению показаний
 * монотонных часов. Ошибка тогда была до загрузки, и с неё прошло
 * не меньше, чем с загрузки, — засчитывается только это время. Поэтому перезагрузка паузу не
 * сокращает, а продлить её может не больше чем на одну полную паузу.
 */
class PinAttemptPolicy @Inject constructor(
    private val clock: Clock,
    private val monotonic: MonotonicClock
) {

    /** Момент, до которого ввод запрещён, или `null`, если вводить можно. */
    fun lockedUntil(attempts: PinAttempts): Instant? =
        remaining(attempts, monotonic.elapsedMillis())?.let { clock.instant() + it }

    /** Конец паузы UI-замка в миллисекундах с загрузки устройства, включая сон. */
    fun lockedUntilElapsed(attempts: PinAttempts): Long? {
        val now = monotonic.elapsedMillis()
        return remaining(attempts, now)?.let { now + it.toMillis() }
    }

    /** Закрепляет обнаруженную перезагрузку для старой записи без номера загрузки. */
    fun restore(attempts: PinAttempts): PinAttempts {
        val oldPause = attempts.bootCount == null && attempts.lockoutMillis > 0L
        if (!oldPause || monotonic.elapsedMillis() >= attempts.lockoutStartedAtElapsed) return attempts
        return attempts.copy(lockoutStartedAtElapsed = 0L, bootCount = monotonic.bootCount)
    }

    /** Сколько ещё длится пауза; `null` — паузы нет или она закончилась. */
    private fun remaining(attempts: PinAttempts, now: Long): Duration? {
        if (attempts.lockoutMillis <= 0L) return null
        val boot = monotonic.bootCount
        val rebooted = now < attempts.lockoutStartedAtElapsed ||
            (boot != null && attempts.bootCount != null && boot != attempts.bootCount)
        val served = if (rebooted) now else now - attempts.lockoutStartedAtElapsed
        val left = attempts.lockoutMillis - served
        return if (left > 0) Duration.ofMillis(left) else null
    }

    /** Лимит исчерпан — данные подлежат стиранию. */
    fun isExhausted(attempts: PinAttempts): Boolean = attempts.failures >= MAX_FAILURES

    /** Сколько попыток осталось до стирания. */
    fun attemptsLeft(attempts: PinAttempts): Int = (MAX_FAILURES - attempts.failures).coerceAtLeast(0)

    /** Учёт с ещё одной ошибкой: счётчик, пауза и её точка отсчёта на монотонных часах. */
    fun afterFailure(attempts: PinAttempts): PinAttempts {
        val failures = attempts.failures + 1
        val lockout = LOCKOUTS.getOrNull(failures - FREE_FAILURES - 1)
        return PinAttempts(
            failures = failures,
            lockoutMillis = lockout?.toMillis() ?: 0L,
            lockoutStartedAtElapsed = monotonic.elapsedMillis(),
            bootCount = if (lockout != null) monotonic.bootCount else null
        )
    }

    companion object {
        /** Ошибки без паузы. */
        const val FREE_FAILURES = 4

        /** Ошибка с этим номером стирает данные. */
        const val MAX_FAILURES = 10

        /** Паузы после ошибок №5…№9. */
        val LOCKOUTS: List<Duration> = listOf(
            Duration.ofSeconds(30),
            Duration.ofMinutes(1),
            Duration.ofMinutes(5),
            Duration.ofMinutes(15),
            Duration.ofHours(1)
        )
    }
}
