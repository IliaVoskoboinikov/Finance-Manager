# `:core:security`

**English** · [Русский](README.ru.md)

## Responsibility

Cryptographic primitives.

- `CryptoManager` (`AndroidCryptoManager`, AES/GCM, Android KeyStore) replaces deprecated `androidx.security.crypto`. `:core:auth` encrypts JWTs before writing to DataStore. `:feature:security` encrypts the PIN hash (PBKDF2 with salt) before writing to SharedPreferences.
- SQLCipher database key (DEK) and wrapping:
  - `DekEnvelope` wraps the DEK at `OPEN`, `DEVICE` and `PIN` levels. PIN uses Keystore outside and a PIN-derived key inside. `BiometricEnvelope` supplies ciphers for `BiometricPrompt.CryptoObject`.
  - `KeystoreKeys` (`AndroidKeystoreKeys`) uses a unique alias per wrap. A missing key raises `KeyUnavailableException` without recreation.
  - `KeysetStore` (`DataStoreKeysetStore`) stores the keyset and failed PIN counts atomically in `noBackupFilesDir/security/keyset.preferences_pb`.
  - `PinKeyDerivation` uses PBKDF2-HMAC-SHA256. `PinAttemptPolicy` enforces delays and wiping for incorrect PINs. `MonotonicClock` prevents bypass by changing the clock. `AesGcm` provides encryption.

This module handles keys. `:core:database` opens the database and `:core:data` connects them. See [encryption](../../docs/encryption.md).

Instrumentation tests (`src/androidTest`) check wrapping with Android Keystore and PBKDF2 timing. Run `./gradlew :core:security:connectedDebugAndroidTest`.

## Module dependency graph

<!--region graph-->

```mermaid
---
config:
  layout: elk
  elk:
    nodePlacementStrategy: SIMPLE
---
graph TB
    :core:security

    classDef android-library fill:#9BF6FF,stroke:#000,stroke-width:2px,color:#000;
```
