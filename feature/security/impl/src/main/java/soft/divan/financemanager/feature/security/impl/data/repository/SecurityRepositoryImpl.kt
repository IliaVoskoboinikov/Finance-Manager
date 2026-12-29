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

    @Synchronized
    override fun savePin(pin: String) {
        securityLocalDataSource.savePin(PinHasher.hash(pin))
    }

    override fun verifyPin(pin: String): Boolean {
        val storedHash = securityLocalDataSource.getPin() ?: return false
        return PinHasher.verify(pin, storedHash)
    }

    @Synchronized
    override fun unlockUiWithPin(pin: String): PinCheckResult {
        val attempts = readAttempts()
        val status = status(attempts)
        if (status.lockedUntilElapsed != null) return PinCheckResult.LockedOut(status)

        // На L0/L1 максимальная пауза повторяется, стирание данных не предусмотрено.
        val capped = attempts.copy(
            failures = attempts.failures.coerceAtMost(PinAttemptPolicy.MAX_FAILURES - 2)
        )
        val failed = policy.afterFailure(capped)
        // Если запись не удалась, проверять PIN нельзя: иначе перезапуск обнулит штраф.
        return when {
            !securityLocalDataSource.writePinAttempts(failed) -> PinCheckResult.StorageError
            !verifyPin(pin) -> PinCheckResult.Wrong(status(failed))
            resetUiPinAttempts() -> PinCheckResult.Correct
            else -> PinCheckResult.StorageError
        }
    }

    @Synchronized
    override fun uiPinLockStatus(): PinLockStatus = status(readAttempts())

    private fun readAttempts(): PinAttempts {
        val stored = securityLocalDataSource.readPinAttempts()
        val restored = policy.restore(stored)
        if (restored != stored) securityLocalDataSource.writePinAttempts(restored)
        return restored
    }

    @Synchronized
    override fun resetUiPinAttempts(): Boolean {
        val previous = securityLocalDataSource.readPinAttempts()
        if (securityLocalDataSource.writePinAttempts(PinAttempts())) return true
        // commit() меняет кеш даже при сбое записи. Возвращаем прежний учёт и в память.
        securityLocalDataSource.writePinAttempts(previous)
        return false
    }

    private fun status(attempts: PinAttempts) =
        PinLockStatus(lockedUntilElapsed = policy.lockedUntilElapsed(attempts))

    override fun isPinSet(): Boolean {
        return securityLocalDataSource.isPinSet()
    }

    override fun observePinSet(): Flow<Boolean> = securityLocalDataSource.observePinSet()

    @Synchronized
    override fun deletePin() {
        securityLocalDataSource.deletePin()
    }
}
