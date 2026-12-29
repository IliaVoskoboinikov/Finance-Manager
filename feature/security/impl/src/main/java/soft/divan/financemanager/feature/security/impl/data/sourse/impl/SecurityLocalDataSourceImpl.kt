package soft.divan.financemanager.feature.security.impl.data.sourse.impl

import soft.divan.common.di.IoDispatcher
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.CoroutineDispatcher
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import soft.divan.financemanager.core.security.CryptoManager
import soft.divan.financemanager.core.security.keyset.PinAttempts
import soft.divan.financemanager.feature.security.impl.data.sourse.SecurityLocalDataSource
import javax.inject.Inject

private const val PREFS_FILE_NAME = "security_prefs"
private const val USER_PIN_KEY = "user_pin"
private const val PIN_ALIAS = "pin_alias"
private const val PIN_FAILURES = "ui_pin_failures"
private const val PIN_LOCKOUT_MILLIS = "ui_pin_lockout_millis"
private const val PIN_LOCKOUT_STARTED = "ui_pin_lockout_started_elapsed"
private const val PIN_BOOT_COUNT = "ui_pin_boot_count"

/**
 * Хранит PIN (уже хешированный в репозитории) зашифрованным через общий [CryptoManager]
 * (AES/GCM, AndroidKeyStore) в обычных SharedPreferences.
 *
 * Раньше использовался androidx.security.crypto (EncryptedSharedPreferences, deprecated) —
 * теперь крипто-подсистема единая для токенов и PIN.
 */
class SecurityLocalDataSourceImpl @Inject constructor(
    @ApplicationContext context: Context,
    private val cryptoManager: CryptoManager,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : SecurityLocalDataSource {

    private val sharedPrefs: SharedPreferences by lazy {
        context.getSharedPreferences(PREFS_FILE_NAME, Context.MODE_PRIVATE)
    }

    override fun savePin(pin: String) {
        val encrypted = cryptoManager.encrypt(pin, PIN_ALIAS)
        sharedPrefs.edit {
            putString(USER_PIN_KEY, encrypted)
            clearPinAttempts()
        }
    }

    override fun getPin(): String? {
        val encrypted = sharedPrefs.getString(USER_PIN_KEY, null) ?: return null
        return runCatching { cryptoManager.decrypt(encrypted, PIN_ALIAS) }.getOrNull()
    }

    override fun isPinSet(): Boolean = sharedPrefs.contains(USER_PIN_KEY)

    override fun readPinAttempts(): PinAttempts = PinAttempts(
        failures = sharedPrefs.getInt(PIN_FAILURES, 0),
        lockoutMillis = sharedPrefs.getLong(PIN_LOCKOUT_MILLIS, 0L),
        lockoutStartedAtElapsed = sharedPrefs.getLong(PIN_LOCKOUT_STARTED, 0L),
        bootCount = sharedPrefs.getInt(PIN_BOOT_COUNT, -1).takeIf { it >= 0 }
    )

    override fun writePinAttempts(attempts: PinAttempts): Boolean = sharedPrefs.edit()
        .putInt(PIN_FAILURES, attempts.failures)
        .putLong(PIN_LOCKOUT_MILLIS, attempts.lockoutMillis)
        .putLong(PIN_LOCKOUT_STARTED, attempts.lockoutStartedAtElapsed)
        .putInt(PIN_BOOT_COUNT, attempts.bootCount ?: -1)
        .commit()

    override fun observePinSet(): Flow<Boolean> = callbackFlow {
        // key == null — файл очищен целиком (API 30+)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == USER_PIN_KEY) trySend(isPinSet())
        }
        sharedPrefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(isPinSet())
        awaitClose { sharedPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
        // Первое чтение SharedPreferences ждёт загрузки файла с диска — не на главном потоке
        .flowOn(ioDispatcher)
        .distinctUntilChanged()

    override fun deletePin() {
        sharedPrefs.edit {
            remove(USER_PIN_KEY)
            clearPinAttempts()
        }
    }

    private fun SharedPreferences.Editor.clearPinAttempts() {
        remove(PIN_FAILURES)
        remove(PIN_LOCKOUT_MILLIS)
        remove(PIN_LOCKOUT_STARTED)
        remove(PIN_BOOT_COUNT)
    }
}
