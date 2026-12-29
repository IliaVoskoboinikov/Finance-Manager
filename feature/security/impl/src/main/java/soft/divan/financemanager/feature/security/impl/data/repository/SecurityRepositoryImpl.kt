package soft.divan.financemanager.feature.security.impl.data.repository

import kotlinx.coroutines.flow.Flow
import soft.divan.financemanager.core.security.keyset.PinAttemptPolicy
import soft.divan.financemanager.core.security.keyset.PinAttempts
import soft.divan.financemanager.feature.security.impl.data.crypto.PinHasher
import soft.divan.financemanager.feature.security.impl.data.sourse.SecurityLocalDataSource
import soft.divan.financemanager.feature.security.impl.domain.repository.SecurityRepository
import soft.divan.financemanager.feature.security.impl.domain.model.PinCheckResult
import soft.divan.financemanager.feature.security.impl.domain.model.PinLockStatus
import javax.inject.Inject

class SecurityRepositoryImpl @Inject constructor(
    private val securityLocalDataSource: SecurityLocalDataSource,
    private val policy: PinAttemptPolicy
) : SecurityRepository {

    // После неудачного commit() кеш уже содержит новую точку отсчёта, а диск — старую.
    private var restorationPending = false

    @Synchronized
    override fun savePin(pin: String) {
        securityLocalDataSource.savePin(PinHasher.hash(pin))
        restorationPending = false
    }

    override fun verifyPin(pin: String): Boolean {
        val storedHash = securityLocalDataSource.getPin() ?: return false
        return PinHasher.verify(pin, storedHash)
    }

    @Synchronized
    override fun unlockUiWithPin(pin: String): PinCheckResult {
        val attempts = readAttempts()
        val status = policy.uiStatus(attempts)
        if (status.lockedUntilElapsed != null) return PinCheckResult.LockedOut(status)

        // На L0/L1 максимальная пауза повторяется, стирание данных не предусмотрено.
        val capped = attempts.copy(
            failures = attempts.failures.coerceAtMost(PinAttemptPolicy.MAX_FAILURES - 2)
        )
        val failed = policy.afterFailure(capped)
        // Если запись не удалась, проверять PIN нельзя: иначе перезапуск обнулит штраф.
        return when {
            !writeAttempts(failed) -> PinCheckResult.StorageError
            !verifyPin(pin) -> PinCheckResult.Wrong(policy.uiStatus(failed))
            resetUiPinAttempts() -> PinCheckResult.Correct
            else -> PinCheckResult.StorageError
        }
    }

    @Synchronized
    override fun uiPinLockStatus(): PinLockStatus = policy.uiStatus(readAttempts())

    private fun readAttempts(): PinAttempts {
        val stored = securityLocalDataSource.readPinAttempts()
        val restored = policy.restore(stored)
        if (restorationPending || restored != stored) {
            restorationPending = true
            writeAttempts(restored)
        }
        return restored
    }

    private fun writeAttempts(attempts: PinAttempts): Boolean {
        val saved = securityLocalDataSource.writePinAttempts(attempts)
        if (saved) restorationPending = false
        return saved
    }

    @Synchronized
    override fun resetUiPinAttempts(): Boolean {
        val previous = securityLocalDataSource.readPinAttempts()
        if (writeAttempts(PinAttempts())) return true
        // commit() меняет кеш даже при сбое записи. Возвращаем прежний учёт и в память.
        writeAttempts(previous)
        return false
    }

    override fun isPinSet(): Boolean {
        return securityLocalDataSource.isPinSet()
    }

    override fun observePinSet(): Flow<Boolean> = securityLocalDataSource.observePinSet()

    @Synchronized
    override fun deletePin() {
        securityLocalDataSource.deletePin()
        restorationPending = false
    }
}

private fun PinAttemptPolicy.uiStatus(attempts: PinAttempts) =
    PinLockStatus(lockedUntilElapsed = lockedUntilElapsed(attempts))
