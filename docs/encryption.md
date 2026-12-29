# Local data encryption

**English** · [Русский](encryption.ru.md)

SQLCipher always encrypts the local database (`finance_manager_db.db`). The protection level determines how the database key is protected. Switching levels rewraps the 32-byte key without rewriting the database, regardless of its size.

| Level | Database key (DEK) storage | User experience | Background sync |
|---|---|---|---|
| **L0** Unprotected key (`NONE` / `OPEN`) | Raw key next to the database | No prompt | Available |
| **L1** Device key (`DEVICE`), default | Wrapped with a non-exportable Keystore key | No prompt | Available |
| **L2** PIN (`PIN`) | Wrapped with a PIN-derived key, then with Keystore | PIN or fingerprint required | Only while the app is open |

`ProtectionLevelMapper` in `core:data` maps `DataProtectionLevel.NONE / DEVICE / PIN` to `KeyLevel.OPEN / DEVICE / PIN` in `core:security`.

---

## 1. Threat model

| Threat | L0 | L1 | L2 |
|---|:-:|:-:|:-:|
| Database file copied alone | ✅ | ✅ | ✅ |
| All app files copied (exploit, forensics or transfer) | ❌ | ✅ | ✅ |
| Someone opens the app on an unlocked phone | ❌¹ | ❌¹ | ✅ |
| PIN guessing through the UI | — | — | ✅ Delays and wipe |
| Bypass using **Forgot PIN?** | — | — | ✅ Wipe and sign out² |
| Root with access to the app's Keystore | ❌ | ❌ | ❌³ |
| Process memory dump | ❌ | ❌ | Partial⁴ |

¹ A configured PIN protects the UI while the database remains open.

² Protection covers local data. After a wipe, a signed-in user's data returns from the server at the next login. L2 is only as strong as account security. If Yandex is already signed in, SSO may take a single tap. L2 protects against someone holding the phone, subject to account access.

³ Root can invoke Keystore as the app. A four-digit PIN has 10,000 possibilities. Local encryption cannot protect against root.

⁴ The key is cleared after opening the database and on close. The JVM and native SQLCipher may retain copies. A process frozen by the system keeps the database open until the app resumes or the process dies (section 6.4).

---

## 2. Key wrapping

```mermaid
flowchart TD
    DEK["DEK — 32 random bytes<br/>raw SQLCipher key"]
    DB[("finance_manager_db.db<br/>always encrypted")]
    DEK -->|"x'…' raw key"| DB

    DEK --> L0["L0: raw DEK in keyset"]
    DEK --> L1["L1: AES-GCM(Keystore db_kek_device_…, DEK)"]
    DEK --> IN["inner layer:<br/>AES-GCM(PBKDF2(PIN, salt), DEK)"]
    IN --> L2["L2: AES-GCM(Keystore db_kek_pin_…, inner layer)"]
    DEK --> BIO["L2 + biometrics:<br/>AES-GCM(Keystore db_kek_bio_…, DEK)"]
```

### Why Keystore wraps the PIN layer

The device-bound outer layer protects the PIN verification step. `DekEnvelope` distinguishes a failed outer layer (`KeyUnavailableException` for a missing key or damaged data) from an incorrect PIN at the inner layer.

### Keystore keys

All use AES-256-GCM with random IVs supplied by Keystore. Each wrap gets a new alias (`<prefix>_<uuid>`). The common `db_kek_` prefix identifies orphaned keys.

| Prefix | Level | Parameters | Rationale |
|---|---|---|---|
| `db_kek_device` | L1 | No user authentication | Background sync can open the database |
| `db_kek_pin` | L2 | `setUnlockedDeviceRequired(true)` on API 28+ | Key unavailable on a locked screen |
| `db_kek_bio` | L2 with biometrics | `setUserAuthenticationRequired(true)` for every operation, `BIOMETRIC_STRONG` only, `setInvalidatedByBiometricEnrollment(true)` | Authentication releases the key for use |

On devices without a secure lock or with firmware issues, `AndroidKeystoreKeys` may create the L2 key without `setUnlockedDeviceRequired`. It remains non-exportable but can be used while the device is locked. A missing or invalidated database key leads to `KeyLost` and recovery. Silent recreation would lose the data permanently.

### Raw key instead of a passphrase

`RawKey` supplies SQLCipher with the DEK as `x'<64 hex>'`. A passphrase would trigger SQLCipher's PBKDF2 on each open. Build the literal in a wipeable `ByteArray` instead of `String`. Clear the original key after building it and clear the literal at close.

### PIN-derived key

`PinKeyDerivation` uses PBKDF2-HMAC-SHA256 with a separate salt from the PIN hash. Store the iteration count alongside the salt so new keysets can use a higher count without migration. The Keystore layer provides device binding.

---

## 3. Keyset

`KeysetStore` and `DataStoreKeysetStore` store the level, raw L0 key or wrapped blob with alias, PIN salt and iterations, and biometric copy in Preferences DataStore at `noBackupFilesDir/security/keyset.preferences_pb`. `PinAttempts` uses separate keys in the same file. Updating the keyset preserves the counter.

- DataStore replaces the whole file via a temporary file and rename. One `edit` atomically writes the keyset.
- `noBackupFilesDir` excludes cloud backup and device transfer. Keystore keys cannot move with the wrapped data. The raw L0 key must also stay local.
- A corrupt value raises `KeyUnavailableException` instead of returning `null`. A wholly corrupt file is replaced with an empty one. An empty keyset beside an existing database means the key is lost.

### Replacing the keyset without losing data

```mermaid
sequenceDiagram
    participant S as ProtectionLevelSwitcher
    participant E as DekEnvelope
    participant KS as Keystore
    participant C as VaultCore
    participant St as KeysetStore

    S->>E: unwrap DEK using current keyset
    S->>E: wrap DEK for new level
    E->>KS: create key with new alias
    S->>C: verify — does new keyset yield the same DEK?
    alt no
        C->>KS: remove new keys
        C-->>S: Failed, old keyset intact
    else yes
        C->>St: write keyset atomically
        C->>KS: remove previous keys
    end
```

If the process dies before the write, the old keyset remains valid. Afterward the new one applies. `VaultCore.deleteOrphans` removes unreferenced keys on the next launch. Unique aliases keep new wraps from overwriting active keys, including PIN changes at the same level.

---

## 4. `DatabaseHolder` — a database that can close

Previously Hilt created the database and DAOs as `@Singleton` instances. L2 requires a PIN before opening and those singletons would retain closed instances. `RoomDatabaseHolder` in `core:database` provides access instead.

```kotlin
interface DatabaseHolder {
    val state: StateFlow<DatabaseState>          // CLOSED / OPEN / CLOSING

    suspend fun open(key: ByteArray)
    suspend fun close()                           // Wait for active operations
    suspend fun wipe()                            // Close and remove files

    suspend fun <T> withDatabase(block: suspend (FinanceManagerDatabase) -> T): T
    fun <T> observe(block: (FinanceManagerDatabase) -> Flow<T>): Flow<T>
    suspend fun <T> bindToCurrentData(block: suspend () -> T): T  // From DataGenerationGuard
}
```

- The holder receives key bytes without depending on `core:security`.
- `withDatabase` holds a lease until the block ends. `close()` enters `CLOSING`, refuses new leases, waits for current operations and then closes. The open check and lease acquisition are atomic. Closing during work could cause `JobCancellationException` indistinguishable from normal cancellation. Closed databases raise `DatabaseLockedException`.
- Nested calls share a lease via the coroutine context. Never change the database lifecycle inside a lease because closing would wait for itself.
- `observe` waits silently while closed and resubscribes to the new instance after reopening.
- `wipe()` starts a new data generation even when locked. `bindToCurrentData` records the generation in the coroutine context. Lease acquisition checks it atomically with the open state and raises `StaleDataException` on mismatch. L2 locking and unlocking retain the generation. See section 6.6.
- Data sources and `RoomTransactionRunner` obtain the database for each call. DAOs are no longer injected.
- Inject `DatabaseFactory`. The app uses `SqlCipherDatabaseFactory`, while Robolectric uses SQLite because the native SQLCipher library cannot load on the JVM. The adapter opens the file immediately to surface wrong keys before the first query. Instrumentation tests cover it.

`LocalDataModule` in `core:data` provides the holder. It needs `@IoDispatcher` from `core:common`. Adding `core:database → core:common` would exceed the graph height limit.

---

## 5. Data states

`LocalDataVault` and `VaultCore` in `core:data` publish `LocalDataState`. `MainActivity` builds the main screen only in `Open`.

```mermaid
stateDiagram-v2
    [*] --> Initializing
    Initializing --> Open: L0/L1 — key without user interaction
    Initializing --> Open: first launch — new DEK, L1
    Initializing --> Locked: L2
    Initializing --> KeyLost: key unavailable
    Locked --> Open: correct PIN or biometrics
    Locked --> Open: tenth failure or forgotten PIN — wipe and sign out
    Open --> Locked: L2 — 5 minutes in background
    Open --> Open: logout — crypto-erasure
    KeyLost --> Initializing: Retry
    KeyLost --> Open: Delete data — fresh L1 database
```

| State | `MainActivity` via `LocalDataGate` |
|---|---|
| `Initializing` or PIN setting pending | Blank background to avoid showing data before the lock |
| `Locked(biometricEnabled)` | `PinLockScreen` with PIN, biometrics and recovery |
| `KeyLost` | `KeyLostScreen` with retry or wipe |
| `Open` with a configured PIN not entered this session | `PinLockScreen` as a UI lock |
| `Open` | `RootNavDisplay` |

The lock and recovery screens replace the graph. `LocalDataHost` retains stacks and input in `rememberSaveableStateHolder` and ViewModels in `MainGraphViewModel`. Unlock or successful recovery restores the previous screen and stack.

Wiping while the graph is hidden resets state and ViewModels before the next frame. `VaultCore.generation` increments in `LocalDataVault.wipe()` before destroying the keyset. Even interrupted cleanup invalidates previous holders. This covers forgotten PIN, the tenth error, recovery and logout, including background session expiry with a retained PIN.

`MainGraphViewModel` records the generation of its session. `LocalDataHost` prevents rendering an obsolete graph until reset. This includes a graph hidden in the same frame after a wipe while the Activity was in the background. `LocalDataState` may remain `Open`. `PinLockEvent.Wiped` is too late when removing the PIN opens the gate, and background logout sends no such event.

A wipe while the graph remains visible does not reset the session. Logout returns to authentication and Navigation 3 clears removed ViewModels. Declining a guest merge keeps stacks and ViewModels. Lists resubscribe to the new database, while one-shot entities retain their previous values.

Generation is process-local. After a background wipe and process death, saved Activity state can restore old navigation keys until `RootNavDisplay` redirects to sign-in. The database is already new.

Hidden graph ViewModels retain displayed data in memory during `DATA_LOCK`. Navigation 3 does not clear them when the whole `NavDisplay` leaves composition.

`AppLockViewModel` stores the unlocked state across Activity recreation but not process death. `rememberSaveable` previously let restoring from Recents bypass the PIN after process death, as observed on an emulator. Synchronous background reset prevents a visible frame before the lock. A new PIN entered twice in Settings does not immediately lock the app.

`VaultCore.exclusive` serializes key operations with a mutex and `@IoDispatcher`.

---

## 6. Scenarios

### 6.1 Startup

`App.onCreate` starts `InitializeLocalDataUseCase` first, including processes launched for WorkManager.

| Case | Behavior |
|---|---|
| First launch | Create DEK and L1 keyset before the database to avoid false key loss. `onCreate` seeds 24 categories. |
| L0 / L1 | Open before UI without user action |
| L2 | Keep closed until PIN or biometrics |
| Existing file without keyset | `KeyLost` |
| Unencrypted SQLite file (`SQLite format 3\0`) without keyset | Preserve the file and show `KeyLost` recovery |
| Missing Keystore key, corrupt or unreadable keyset, rejected SQLCipher key | `KeyLost` |

Remove orphaned Keystore keys before opening.

### 6.2 PIN unlock (L2)

```mermaid
sequenceDiagram
    participant UI as PinLockScreen
    participant R as LocalDataAccessRepository
    participant U as PinUnlocker
    participant P as PinAttemptPolicy
    participant E as DekEnvelope
    participant H as DatabaseHolder

    UI->>R: unlockWithPin(pin)
    R->>U: unlockWithPin
    U->>P: lockout active?
    alt lockout continues
        U-->>UI: LockedOut(until deadline)
    else
        U->>U: record failure before verification
        U->>E: unwrap Keystore then PIN layer, verify via GCM tag
        alt correct PIN
            U->>H: open(DEK), reset failures
            U-->>UI: Success
        else incorrect PIN, fewer than ten failures
            U-->>UI: WrongPin(remaining attempts and delay)
        else tenth failure
            U-->>R: Exhausted
            R->>R: logout → crypto-erasure
            R-->>UI: Wiped
        end
    end
```

Record failures before verification to prevent process termination from bypassing the counter. Undo that increment when the Keystore layer fails because PIN verification never ran. A temporary Keystore error should not cause delays or wipes on retry.

If key recovery succeeds but opening fails, e.g. damaged file or full disk, publish `KeyLost` and reset the PIN counter because the PIN was valid. After the tenth failure wipe outside the vault lock. Logout invokes `DatabaseCleanupManager` and would otherwise wait for itself.

### 6.3 Biometric unlock (L2)

The biometric copy is a separate DEK wrap with `db_kek_bio_…`. `BiometricPrompt` separates the two stages.

```mermaid
sequenceDiagram
    participant UI as PinLockScreen
    participant B as LocalDataBiometrics
    participant KS as Keystore
    participant BP as BiometricPrompt

    UI->>B: startUnlock()
    B->>KS: cipher with key db_kek_bio_…
    alt key invalidated by new fingerprint
        B->>B: remove copy, keep PIN and data
        B-->>UI: null
    else
        B-->>UI: session with cipher
        UI->>BP: authenticate(CryptoObject(cipher))
        BP-->>UI: cipher unlocked
        UI->>B: finishUnlock(session)
        B->>B: unwrap DEK and open database
    end
```

- Only `BIOMETRIC_STRONG` supports this `CryptoObject` flow.
- Enrollment requires a PIN to confirm ownership and obtain the DEK. Settings offers biometrics immediately after switching to L2.
- The presentation layer receives an opaque session exposing only the cipher.
- Remove the copy only for a missing or invalidated key. Keep it on `KeystoreUnreadableException` because the failure may be temporary. Use PIN until the next attempt.
- Changing PIN preserves the independent copy. Leaving L2 removes it.
- Successful biometric unlock resets failed attempts like a valid PIN.

### 6.4 Backgrounding (L2)

The UI locks immediately. `LocalDataAutoLock` observes `ProcessLifecycleOwner` and closes the database after five minutes in the background. Short app switches allow writes and sync to continue. Closing waits for active operations and publishes `Locked` immediately.

Android may freeze cached processes before the timer fires. On return, check elapsed time and close overdue databases before showing data. In device testing, a process frozen for hours closed the database on return (`DatabaseHolder: Database closed`) and displayed the PIN screen.

### 6.5 Changing protection level

```mermaid
flowchart TD
    A[Level selected] --> B{Which level?}
    B -->|L0| C0["Dialog: key stored alongside data"]
    B -->|L1 from L2| C1["Dialog: no PIN required, sync resumes"]
    B -->|L2| C2["Dialog: background sync unavailable,<br/>forgotten PIN means wipe and sign-in.<br/>Guests lose data permanently"]
    C2 --> D{PIN configured?}
    D -->|no| E[Create PIN]
    D -->|yes| F[Enter current PIN]
    E --> G{Signed in?}
    F --> G
    G -->|yes| H[Drain outbox]
    H -->|unsent entries or offline| X["Rejected: unsent changes"]
    H -->|empty| I[Rewrap DEK → verify → save]
    G -->|guest| I
    C0 --> I
    C1 --> P[Enter PIN] --> I
    I --> J[Offer biometrics on switching to L2]
```

- L2 disables background sync. Drain the outbox first. Remaining entries or delivery failure return `UnsentChanges`.
- Settings PIN errors do not count against attempts because data is already open.
- Reset the counter for the new level.
- Downgrade before deleting the PIN to preserve access to the wrapped DEK.

### 6.6 Recovery and wiping

| Scenario | Removed | Logout | Reason |
|---|---|---|---|
| `KeyLost` on L0/L1 → delete data | Database and keys | No | Restore from the server with the session. Warn guests about data loss. |
| `KeyLost` on L2 or unknown level | Database and keys | Yes | Prevent bypassing the PIN |
| Forgotten PIN on L2 | Database and keys | Yes | Same reason |
| Tenth failed PIN | Database and keys | Yes | Same reason |
| Logout | Database and keys | — | Crypto-erasure instead of `DELETE` |

`LocalDataVault.wipe` destroys the keyset and Keystore keys before removing files and creating a fresh L1 database. The old file becomes unreadable even if the process dies before file deletion. Earlier row deletion left readable data in free SQLite pages with the same key.

`core:auth` initiates logout via `AuthStateHolder` → `DatabaseCleanupManager`. `CryptoShredCleanupManager` therefore lives in `core:data`. Both authenticated and guest warnings mention loss of unsent changes.

#### Sign-out during synchronization

Sync releases database leases during network requests so wiping need not wait for timeouts. A late response could insert the previous user's data into the next database. Autoincrement `sequenceNo` also restarts, so acknowledging an old entry could close an unrelated new entry.

Pulls (`*SyncManagerImpl.pullServerData` and `pullFromRemoteForAccount`), category refresh (`CategoryRepositoryImpl.getByType`) and `OutboxProcessor.process` run inside `bindToCurrentData`. After wiping, `withDatabase` raises `StaleDataException`. `observe` does not check generation and emits new data.

Pull fails through `safeDbCall` returning `false` or an exception. Queue processing stops as on a locked database. `OutboxEntryHandler` does not consume an attempt or create a false dead letter. `SyncCoordinator` requests retry. Pre-existing leases finish on the old database before its files and keys are destroyed. `refreshFromServer` requires a matching row snapshot, so no additional binding is needed.

The guard protects the local database. Requests already sent can still complete on the server. Logout leaves WorkManager jobs in place. Cancellation would not stop repository pulls or in-flight requests, and periodic work is recreated only at process startup. New requests without a session encounter `GuestModeBlocked` or `Unauthorized`.

### 6.7 Background sync

- `SyncWorker` waits for initialization. If locked or missing a key, return `Result.success()` without work to avoid repeated retries.
- `SyncInitializer` starts one-time sync whenever data enters `Open`. This occurs at startup for L0/L1 and on each unlock for L2.

---

## 7. PIN attempts and hashing

| Consecutive failure | Result |
|---|---|
| 1–4 | No penalty |
| 5 / 6 / 7 / 8 / 9 | 30 seconds / 1 minute / 5 minutes / 15 minutes / 1 hour |
| Before the tenth | After the ninth delay and whenever the lock appears, warn that the next failure will wipe data. Use the counter. |
| 10 | Wipe and logout |

### Delays and clock changes

`SystemClock.elapsedRealtime` measures time since boot including sleep. `PinAttempts.lockoutMillis` and `lockoutStartedAtElapsed` store the duration and start. Wall-clock changes cannot alter the delay.

```
elapsed = sameBoot ? now − start : now      // now is elapsedRealtime
remaining = duration − elapsed
```

A reading below the start indicates a reboot. Only elapsed time since boot counts. Rebooting cannot shorten the delay and may extend it by at most one full delay. `BOOT_COUNT` is unnecessary. Wall time only supplies the UI deadline. Changing it can distort the display, but attempts still return `LockedOut` without counting and supply the correct deadline.

The persistent counter enforces the ten-attempt limit. The root limitation is described in section 1.

`PinHasher` stores the salted PBKDF2 hash encrypted via `CryptoManager` at all levels. L0/L1 use it for the UI lock and settings confirmations without attempt limits. At L2 the lock unwraps the key with attempt counting. Settings also unwraps the key without counting. The hash requires Keystore access to decrypt.

---

## 8. Screen, backups and network cache

- `FLAG_SECURE` is enabled by default through the hide-content toggle. Set it before the first frame to prevent a Recents preview before settings load. Compose dialogs inherit it through `SecureFlagPolicy.Inherit`.
- `data_extraction_rules.xml` (API 31+) and `backup_rules.xml` exclude `root`, `file`, `database`, `sharedpref` and `external` from backup and transfer. On Android 12+ `allowBackup="false"` alone does not disable transfer. Keys are also in `noBackupFilesDir`.
- OkHttp caching is disabled. API responses contained plaintext amounts in `cacheDir`. `LegacyHttpCache` removes `cacheDir/http_cache` at startup.

---

## 9. Database structure, seeding and migration

- `createFromAsset` uses plaintext SQLite and is incompatible with encryption. `DefaultCategories` and `SeedDatabaseCallback` seed 24 categories on creation, including after reset.
- Room 9 → 10 automatically migrates transactions without the account server ID copy. The same key encrypts the file. Room refuses to open without a migration path. See [schema support](bd.md).

---

## 10. Measurements

| Measurement | Result | Environment |
|---|---|---|
| Raw key `x'…'` | 18–20 ms | Pixel 7 emulator API 36 (`SqlCipherDatabaseFactoryTest`) |
| Passphrase with SQLCipher KDF | 482 ms vs 40 ms with raw key | Pixel 7 API 36 |
| PBKDF2 at 310,000 / 100,000 / 50,000 iterations | 3.7 s / 1.1 s / 0.58 s | API 36 arm64 emulator, BouncyCastle |
| New keysets | 50,000 (`PinKeyDerivation.DEFAULT_ITERATIONS`) | Target around 0.5 s |

`net.zetetic:sqlcipher-android` 4.17.0 supports the project's SDK 36. Version 4.18+ requires `compileSdk 37`. Native library alignment for 16 KB pages was checked on all four ABIs.

---

## 11. Differences from the baseline

| Plan | Implementation | Reason |
|---|---|---|
| JSON and `AtomicFile` | Preferences DataStore | Atomic writes, level Flow and corruption handling |
| Fixed `db_kek_l1` / `l2` / `bio` aliases | New alias per wrap | Safe replacement including PIN changes |
| Latest stable SQLCipher | 4.17.0 | SDK requirement |
| Remove PIN hash at L2 | Retain at all levels | L0/L1 confirmations and UI lock, L2 unwraps the key |
| One `LocalDataProtectionRepository` | `LocalDataAccessRepository` and `DataProtectionRepository` | Separate access and configuration responsibilities |
| `closeWhenIdle` | `close()` with `CLOSING` | Refuse new leases and finish old ones |
| One-time sync at startup | Each `Open` | L2 requires unlock |
| Always remove unencrypted files | Only on explicit reset | Preserve existing data without a keyset |

---

## 12. Exclusions

- Root protection, as discussed in section 1.
- Whole-file encryption of DataStore and SharedPreferences. `CryptoManager` protects tokens and PINs. Other settings are nonsensitive.
- Server data, protection and changes.
- Device transfer, intentionally excluded in section 8.

---

## 13. Tests

| Level | Scope | Location |
|---|---|---|
| JVM | AES-GCM, PBKDF2, wrapping, layer order and biometric copy with fake Keystore | `core/security/src/test/.../crypto`, `.../keyset` |
| JVM | Attempt policy, clock changes and reboot | `PinAttemptPolicyTest` |
| JVM | Atomic keyset storage, corruption and attempts | `DataStoreKeysetStoreTest` |
| JVM | Key creation and fallback without `setUnlockedDeviceRequired` | `AndroidKeystoreKeysTest` |
| Robolectric | Leases, closing, `observe`, seeding, unknown versions and file detection | `core/database/src/test/.../holder`, `seed` |
| Robolectric | State transitions, changes, failures, biometrics, orphans and wiping | `core/data/src/test/.../vault`, `.../repository` |
| JVM | Closed database, sync on `Open` and auto-lock | `sync/src/test`, `LocalDataAutoLockTest` |
| JVM | Lock, settings and recovery ViewModels | `feature/security/impl/src/test` |
| Emulator | SQLCipher encryption, incorrect keys, clearing, speed and local date ranges | `SqlCipherDatabaseFactoryTest` |
| Emulator | Real Keystore and PBKDF2 timing | `KeystoreEnvelopeTest` |
| Emulator | First launch, protection changes, PIN and erasure | `EncryptedVaultEndToEndTest` |

Run `./gradlew connectedDebugAndroidTest` on an emulator. See [device tests](../.github/workflows/device-tests.yml).

---

## Key files

| File | Role |
|---|---|
| `core/security/.../keyset/DekEnvelope.kt` | DEK wrapping and layer order |
| `core/security/.../keyset/BiometricEnvelope.kt` | Ciphers for `CryptoObject` enrollment and unlock |
| `core/security/.../keyset/Keyset.kt` | Keyset and attempt counter |
| `core/security/.../keyset/impl/DataStoreKeysetStore.kt` | Atomic DataStore storage |
| `core/security/.../keyset/PinAttemptPolicy.kt` | PIN delays and wipe |
| `core/security/.../crypto/PinKeyDerivation.kt` | PBKDF2 and iteration calibration |
| `core/security/.../keystore/impl/AndroidKeystoreKeys.kt` | Keystore aliases without silent regeneration |
| `core/database/.../holder/RoomDatabaseHolder.kt` | Leases, close and `observe` |
| `core/database/.../holder/SqlCipherDatabaseFactory.kt` | Open with SQLCipher |
| `core/database/.../holder/RawKey.kt` | Raw key `x’…’` without `String` |
| `core/database/.../holder/DatabaseFiles.kt` | Detect unencrypted database files |
| `core/database/.../seed/SeedDatabaseCallback.kt` | Seed 24 categories |
| `core/database/.../db/DatabaseDefaults.kt` | Shared seeding configuration |
| `core/data/.../vault/VaultCore.kt` | Key operations, state and replacement protocol |
| `core/data/.../vault/LocalDataVault.kt` | Initialization, locking and crypto-erasure |
| `core/data/.../vault/PinUnlocker.kt` | PIN unlock and attempts |
| `core/data/.../vault/ProtectionLevelSwitcher.kt` | Protection level and PIN changes |
| `core/data/.../vault/BiometricVault.kt` | Biometric key copy |
| `core/data/.../vault/CryptoShredCleanupManager.kt` | Wipe on logout |
| `core/data/.../repository/LocalDataAccessRepositoryImpl.kt` | Access, unlock and recovery |
| `core/data/.../repository/DataProtectionRepositoryImpl.kt` | Drain outbox before L2 |
| `core/data/.../di/LocalDataModule.kt` | Holder and generation guard providers |
| `core/domain/.../model/LocalDataState.kt` | Data states |
| `app/.../presenter/MainActivity.kt` | Data gate and `FLAG_SECURE` |
| `app/.../presenter/AppLockViewModel.kt` | Unlock state until backgrounding or process death |
| `app/.../lifecycle/LocalDataAutoLock.kt` | Background closure for L2 |
| `app/.../App.kt` | Initialize keys before UI |
| `feature/security/impl/.../presenter/screen/SecurityScreen.kt` | Level, PIN, biometrics and display settings |
| `feature/security/impl/.../presenter/screen/PinLockScreen.kt` | PIN lock, delays, biometrics and recovery |
| `feature/security/impl/.../presenter/screen/KeyLostScreen.kt` | Lost key recovery |
| `feature/security/impl/.../presenter/util/BiometricAuthenticator.kt` | `androidx.biometric` and `CryptoObject` |
| `sync/.../worker/SyncWorker.kt` | Skip sync when closed |
| `sync/.../initializers/SyncInitializer.kt` | Sync on every open |
| `core/network/.../util/LegacyHttpCache.kt` | Remove legacy HTTP cache |
| `app/src/main/res/xml/data_extraction_rules.xml` | Backup and transfer exclusions |
