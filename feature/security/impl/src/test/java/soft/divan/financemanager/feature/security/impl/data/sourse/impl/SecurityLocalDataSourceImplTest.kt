package soft.divan.financemanager.feature.security.impl.data.sourse.impl

import android.content.Context
import android.content.SharedPreferences
import android.os.Looper
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import soft.divan.financemanager.core.security.CryptoManager
import soft.divan.financemanager.core.security.keyset.PinAttempts

@RunWith(RobolectricTestRunner::class)
class SecurityLocalDataSourceImplTest {

    private val cryptoManager = mockk<CryptoManager>()
    private val dataSource = SecurityLocalDataSourceImpl(
        RuntimeEnvironment.getApplication(),
        cryptoManager,
        UnconfinedTestDispatcher()
    )

    @Test
    fun `savePin encrypts the value and isPinSet becomes true`() {
        every { cryptoManager.encrypt(HASH, any()) } returns ENCRYPTED

        dataSource.savePin(HASH)

        assertThat(dataSource.isPinSet()).isTrue()
    }

    @Test
    fun `getPin returns the decrypted value`() {
        every { cryptoManager.encrypt(HASH, any()) } returns ENCRYPTED
        every { cryptoManager.decrypt(ENCRYPTED, any()) } returns HASH
        dataSource.savePin(HASH)

        assertThat(dataSource.getPin()).isEqualTo(HASH)
    }

    @Test
    fun `getPin returns null when nothing is stored`() {
        assertThat(dataSource.getPin()).isNull()
        assertThat(dataSource.isPinSet()).isFalse()
    }

    @Test
    fun `getPin returns null when decryption fails`() {
        every { cryptoManager.encrypt(any(), any()) } returns ENCRYPTED
        every { cryptoManager.decrypt(any(), any()) } throws RuntimeException("decrypt failed")
        dataSource.savePin(HASH)

        assertThat(dataSource.getPin()).isNull()
    }

    @Test
    fun `deletePin clears the stored pin`() {
        every { cryptoManager.encrypt(any(), any()) } returns ENCRYPTED
        dataSource.savePin(HASH)

        dataSource.deletePin()

        assertThat(dataSource.isPinSet()).isFalse()
    }

    @Test
    fun `attempts survive recreation and are cleared when pin is replaced or deleted`() {
        every { cryptoManager.encrypt(any(), any()) } returns ENCRYPTED
        val attempts = PinAttempts(5, 30_000L, 10_000L, bootCount = 7)
        dataSource.savePin(HASH)
        assertThat(dataSource.writePinAttempts(attempts)).isTrue()

        val reopened = SecurityLocalDataSourceImpl(
            RuntimeEnvironment.getApplication(),
            cryptoManager,
            UnconfinedTestDispatcher()
        )
        assertThat(reopened.readPinAttempts()).isEqualTo(attempts)
        reopened.savePin(HASH)
        assertThat(dataSource.readPinAttempts()).isEqualTo(PinAttempts())
        dataSource.writePinAttempts(attempts)
        reopened.deletePin()
        assertThat(dataSource.readPinAttempts()).isEqualTo(PinAttempts())
    }

    @Test
    fun `attempts are committed synchronously and the write failure is returned`() {
        val context = mockk<Context>()
        val preferences = mockk<SharedPreferences>()
        val editor = mockk<SharedPreferences.Editor>(relaxUnitFun = true)
        every { context.getSharedPreferences(any(), any()) } returns preferences
        every { preferences.edit() } returns editor
        every { editor.putInt(any(), any()) } returns editor
        every { editor.putLong(any(), any()) } returns editor
        every { editor.commit() } returns false
        val store = SecurityLocalDataSourceImpl(context, cryptoManager, UnconfinedTestDispatcher())

        assertThat(store.writePinAttempts(PinAttempts(5, 30_000L, 10_000L))).isFalse()
        verify(exactly = 1) { editor.commit() }
        verify(exactly = 0) { editor.apply() }
    }

    @Test
    fun `observePinSet follows saves and deletions`() = runTest {
        every { cryptoManager.encrypt(any(), any()) } returns ENCRYPTED
        val values = mutableListOf<Boolean>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            dataSource.observePinSet().collect { values += it }
        }

        dataSource.savePin(HASH)
        shadowOf(Looper.getMainLooper()).idle()
        dataSource.deletePin()
        shadowOf(Looper.getMainLooper()).idle()

        assertThat(values).containsExactly(false, true, false)
        job.cancel()
    }

    private companion object {
        const val HASH = "salt:hash"
        const val ENCRYPTED = "encrypted-blob"
    }
}
