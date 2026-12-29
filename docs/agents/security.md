# Security

## Secrets Management
*   **Never** hardcode secrets, API keys, or tokens in source code.
*   Build secrets (`API_TOKEN`, `YANDEX_CLIENT_ID`) are read from an environment variable, falling back to
    `local.properties` for local development. Keystore credentials (`KEYSTORE_PASSWORD` / `KEY_ALIAS` /
    `KEY_PASSWORD`) are read from environment variables only.
*   Use CI/CD secrets for release builds. `release.jks` and `google-services.json` are gitignored.
*   GitHub Actions: never put `${{ … }}` into a `run:` script — pass the value through `env:` and use
    `"$VAR"`. Text that reaches the runner (commit messages, branch and task names) would otherwise run
    as shell. In `curl` multipart, send text fields with `--form-string`: `-F` reads a value that
    starts with `@` or `<` as a file. Reference: `.github/actions/send-file-tg`.

## Data Protection
*   Encrypt sensitive values with the project's own **`CryptoManager`** (`core:security`) —
    AES/GCM backed by the Android KeyStore. Do **not** use the deprecated
    `androidx.security.crypto` (`EncryptedSharedPreferences` / `MasterKey`).
*   Current usage:
    *   **JWT tokens** — encrypted via `CryptoManager` and stored in DataStore (`core:auth`).
    *   **PIN** — hashed first (PBKDF2 + salt, `PinHasher`), then the hash is encrypted via
        `CryptoManager` and stored in SharedPreferences (`feature:security`).
    *   **Local database** — always SQLCipher; the database key (DEK) is wrapped per protection
        level (`core:security` `DekEnvelope`) and stored in a `noBackupFilesDir` DataStore. Design:
        [`docs/encryption.md`](../encryption.md).
*   Never store secrets/PII in plaintext and never lift a raw secret/PIN into the presentation
    layer — expose only a `verify(...)` operation, not the stored value.

## Database Key Rules
*   **Keystore outside, PIN inside** on the PIN level: `AES-GCM(Keystore, AES-GCM(PIN key, DEK))`.
    Never reverse the layers — a PIN layer on the outside makes offline brute force possible.
*   **Never silently recreate** a missing or invalidated Keystore key for the database: that loses
    the data. Surface `KeyUnavailableException` → `LocalDataState.KeyLost` instead. Do not reuse
    `AndroidCryptoManager` (it recreates keys on errors) for database keys — use `KeystoreKeys`.
*   **Changing the keyset** goes through `VaultCore`: build → `verify` (unwraps to the same DEK) →
    atomic write → delete unreferenced Keystore aliases. Every wrap gets a new alias.
*   Keep key bytes in `ByteArray`/`CharArray` (never `String`) and wipe them (`fill(0)`) after use;
    the DEK and the biometric `Cipher` session never reach the presentation layer.
*   PIN attempts on the lock screen are counted **before** verification (`PinAttemptPolicy`);
    at L0/L1 the UI lock repeats the one-hour pause after the ninth failure, without wiping data.
    At L2 the 10th failure wipes the data and signs out. Sign-out/wipe must run outside `VaultCore`'s
    lock (sign-out itself calls the wipe).
*   PIN lockouts are measured on `MonotonicClock` (`elapsedRealtime`), never on the wall clock —
    the user can move the wall clock forward to skip a pause. The wall `Clock` only turns the
    remaining time into an `Instant` for L2. L0/L1 use an elapsed deadline. Persist the boot
    count with each pause so a previous boot's timestamp cannot restart an expired pause.
    On L0/L1 successful biometrics unlock the UI even if resetting the PIN counter fails.
    Keep the previous counter in that case.
*   Biometrics unlock the DEK only via `BiometricPrompt.CryptoObject` with `BIOMETRIC_STRONG`;
    an invalidated or missing biometric key removes the biometric copy (PIN remains), it never wipes
    data; an unreadable Keystore (`KeystoreUnreadableException`) is treated as transient and keeps
    the copy.

## Screen & Backups
*   `FLAG_SECURE` is a user setting that is **on by default**; `MainActivity` adds it before the
    first frame and clears it only after reading the setting.
*   `data_extraction_rules.xml` / `backup_rules.xml` exclude every domain from cloud backup and
    device transfer (on Android 12+ `allowBackup="false"` does not disable device transfer).
*   The OkHttp response cache is disabled: API responses must not land in `cacheDir` as plain text.

## Transport
*   Production traffic MUST use **HTTPS**; do not ship `usesCleartextTraffic="true"`.
*   Current pre-release state: `BuildConfig.HOST` points to the test backend `http://yourflow.pro/` in both
    `debug` and `release` (`core/network/build.gradle.kts`), and `app/src/main/AndroidManifest.xml` sets
    `usesCleartextTraffic="true"`. Cleartext is deliberately allowed for this test backend only; switching
    to HTTPS before a production backend is task FM-99 on the board. Don't add new cleartext endpoints.

## Logging Restrictions
*   Use `android.util.Log` (the project's current convention).
*   `LoggingInterceptor` logs bodies at `BODY` level only in debug and `NONE` in release — no
    request/response bodies or `Authorization` headers end up in release logs.
*   **No PII, credentials, or tokens in logs** — including messages passed to `ErrorLogger`
    (Crashlytics).
*   **Exception text is data, not ours.** Libraries put the values they parse into it
    (`DateTimeParseException: Text '<value>' could not be parsed`, Gson `JsonReader`:
    `Expected a long but was <value>`). `CrashlyticsLogger` therefore sends only the type and
    stack of every `cause` (`redacted()`), and the same copy goes to release logcat; the full text
    is logcat-only in debug. Strings handed to `ErrorLogger` go out as is, so never build them from
    `throwable.message` or server text (e.g. the HTTP reason phrase) — use the type
    (`javaClass.simpleName`), ids and codes. This covers strings that reach it indirectly too,
    e.g. the outbox `reason` (`OutboxCallOutcome`). In release, `App.onCreate` installs
    `installFatalErrorRedaction()` to pass sanitized JVM exceptions to the previous default
    handler. This does not cover earlier startup failures, native crashes or thread handlers
    that bypass the default handler.
*   Money parsing goes through `BigDecimalTypeAdapter` (`core:network`): a malformed amount
    becomes `JsonSyntaxException("Malformed decimal at <json path>")`, without the value and
    without the `NumberFormatException` cause. On Android 8–11 (Harmony `java.math`)
    `BigDecimal(String)` puts the whole number into its error (`For input string: "…"`), and Gson's
    built-in adapter writes `Failed parsing '<amount>'` — don't switch to either.
