package soft.divan.financemanager.feature.security.impl.data.repository

import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import soft.divan.financemanager.core.security.keyset.PinAttemptPolicy
import soft.divan.financemanager.core.security.keyset.PinAttempts
import soft.divan.financemanager.feature.security.impl.data.crypto.PinHasher
import soft.divan.financemanager.feature.security.impl.data.sourse.SecurityLocalDataSource
import soft.divan.financemanager.feature.security.impl.domain.model.PinCheckResult
import soft.divan.financemanager.feature.security.impl.domain.model.PinLockStatus
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class SecurityRepositoryImplTest {

    private val dataSource = mockk<SecurityLocalDataSource>(relaxed = true)
    private val now = Instant.parse("2026-09-01T12:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private var elapsed = 0L
    private val policy = PinAttemptPolicy(clock) { elapsed }
    private val repository = SecurityRepositoryImpl(dataSource, policy)

    @Before
    fun setup() {
        mockkObject(PinHasher)
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `savePin stores the hashed pin, never the raw pin`() {
        every { PinHasher.hash(PIN) } returns HASH

        repository.savePin(PIN)

        verify { dataSource.savePin(HASH) }
        verify(exactly = 0) { dataSource.savePin(PIN) }
    }

    @Test
    fun `verifyPin returns false when no pin is stored`() {
        every { dataSource.getPin() } returns null

        assertThat(repository.verifyPin(PIN)).isFalse()
        verify(exactly = 0) { PinHasher.verify(any(), any()) }
    }

    @Test
    fun `verifyPin delegates to PinHasher with the stored hash`() {
        every { dataSource.getPin() } returns HASH
        every { PinHasher.verify(PIN, HASH) } returns true

        assertThat(repository.verifyPin(PIN)).isTrue()
        verify { PinHasher.verify(PIN, HASH) }
    }

    @Test
    fun `verifyPin returns false when PinHasher rejects the pin`() {
        every { dataSource.getPin() } returns HASH
        every { PinHasher.verify(any(), any()) } returns false

        assertThat(repository.verifyPin("0000")).isFalse()
    }

    @Test
    fun `isPinSet delegates to the data source`() {
        every { dataSource.isPinSet() } returns true

        assertThat(repository.isPinSet()).isTrue()
    }

    @Test
    fun `deletePin delegates to the data source`() {
        repository.deletePin()

        verify { dataSource.deletePin() }
    }

    @Test
    fun `observePinSet delegates to the data source`() = runTest {
        every { dataSource.observePinSet() } returns flowOf(true)

        assertThat(repository.observePinSet().first()).isTrue()
    }

    @Test
    fun `ui lock increases pauses and repeats the maximum until success`() {
        var attempts = PinAttempts()
        every { dataSource.readPinAttempts() } answers { attempts }
        every { dataSource.writePinAttempts(any()) } answers {
            attempts = firstArg()
            true
        }
        every { dataSource.getPin() } returns HASH
        every { PinHasher.verify(WRONG, HASH) } returns false
        every { PinHasher.verify(PIN, HASH) } returns true

        repeat(PinAttemptPolicy.FREE_FAILURES) {
            assertThat(repository.unlockUiWithPin(WRONG))
                .isEqualTo(PinCheckResult.Wrong(PinLockStatus.UNLIMITED))
        }
        val pauses = PinAttemptPolicy.LOCKOUTS + PinAttemptPolicy.LOCKOUTS.last()
        pauses.forEach { pause ->
            val status = PinLockStatus(lockedUntilElapsed = elapsed + pause.toMillis())
            assertThat(repository.unlockUiWithPin(WRONG)).isEqualTo(PinCheckResult.Wrong(status))
            val reopened = SecurityRepositoryImpl(dataSource, policy)
            assertThat(reopened.uiPinLockStatus()).isEqualTo(status)
            assertThat(reopened.unlockUiWithPin(PIN)).isEqualTo(PinCheckResult.LockedOut(status))
            elapsed += pause.toMillis()
        }
        verify(exactly = 0) { PinHasher.verify(PIN, HASH) }
        assertThat(repository.unlockUiWithPin(PIN)).isEqualTo(PinCheckResult.Correct)
        assertThat(attempts).isEqualTo(PinAttempts())
        assertThat(repository.unlockUiWithPin(WRONG))
            .isEqualTo(PinCheckResult.Wrong(PinLockStatus.UNLIMITED))
        verify(exactly = 0) { dataSource.deletePin() }
    }

    @Test
    fun `attempt is persisted before checking the hash`() {
        every { dataSource.readPinAttempts() } returns PinAttempts()
        every { dataSource.writePinAttempts(any()) } returns true
        every { dataSource.getPin() } returns HASH
        every { PinHasher.verify(WRONG, HASH) } answers {
            verify { dataSource.writePinAttempts(any()) }
            false
        }

        repository.unlockUiWithPin(WRONG)
    }

    @Test
    fun `failed attempt persistence prevents pin verification`() {
        every { dataSource.readPinAttempts() } returns PinAttempts()
        every { dataSource.writePinAttempts(any()) } returns false

        assertThat(repository.unlockUiWithPin(PIN)).isEqualTo(PinCheckResult.StorageError)
        verify(exactly = 0) { dataSource.getPin() }
    }

    @Test
    fun `failed restoration is retried even when preferences cache already changed`() {
        var disk = PinAttempts(5, 30_000L, 600_000L)
        var memory = disk
        var writable = false
        every { dataSource.readPinAttempts() } answers { memory }
        every { dataSource.writePinAttempts(any()) } answers {
            memory = firstArg()
            if (writable) disk = memory
            writable
        }
        elapsed = 30_000L
        assertThat(repository.uiPinLockStatus().lockedUntilElapsed).isNull()
        writable = true
        repository.uiPinLockStatus()
        memory = disk
        elapsed = 600_000L
        val reopened = SecurityRepositoryImpl(dataSource, policy)
        assertThat(reopened.uiPinLockStatus().lockedUntilElapsed).isNull()
        assertThat(disk.failures).isEqualTo(5)
    }

    @Test
    fun `failed biometric reset restores the previous attempt count in memory`() {
        val previous = PinAttempts(5, 30_000L, 0L)
        var stored = previous
        every { dataSource.readPinAttempts() } answers { stored }
        every { dataSource.writePinAttempts(any()) } answers {
            stored = firstArg()
            false
        }

        assertThat(repository.resetUiPinAttempts()).isFalse()
        assertThat(stored).isEqualTo(previous)
        assertThat(repository.unlockUiWithPin(PIN)).isInstanceOf(PinCheckResult.LockedOut::class.java)
        verify(exactly = 0) { dataSource.getPin() }
    }

    @Test
    fun `failed reset after correct pin keeps the lock`() {
        every { dataSource.readPinAttempts() } returns PinAttempts()
        every { dataSource.writePinAttempts(any()) } returns true
        every { dataSource.writePinAttempts(PinAttempts()) } returns false
        every { dataSource.getPin() } returns HASH
        every { PinHasher.verify(PIN, HASH) } returns true

        assertThat(repository.unlockUiWithPin(PIN)).isEqualTo(PinCheckResult.StorageError)
    }

    private companion object {
        const val PIN = "1234"
        const val WRONG = "4321"
        const val HASH = "salt:hash"
    }
}
