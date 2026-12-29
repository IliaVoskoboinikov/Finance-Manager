# `:feature:security:impl`

**English** · [Русский](README.ru.md)

The unavailable-data screen warns about an incompatible preview and an irreversible reset. See [database upgrades](../../../docs/bd.md).

## Responsibility

Protects app and user data.

- **PIN** — `CryptoManager` encrypts the hash (PBKDF2 with salt, `PinHasher`). It verifies the UI lock and confirmations at protection levels without a database PIN. Hashing and encryption take hundreds of milliseconds. Use cases call `savePin` and `verifyPin` inside `withContext(ioDispatcher)`.
- **Lock screen** (`PinLockScreen`) — UI lock and PIN-level database unlock, attempt counting, delays, **Forgot PIN?** (wipe and sign out) and biometric login via `androidx.biometric` and `CryptoObject` (`BiometricAuthenticator`).
- **Recovery** (`KeyLostScreen`) — retry or wipe data when the database key is missing.
- **Settings** (`SecurityScreen`) — protection levels (unprotected key, device key or PIN) with warnings, PIN change and removal, fingerprint login and the hide-content toggle (`FLAG_SECURE`, enabled by default).

`:core:data` and `:core:security` own the database and keys. This feature uses domain repositories and `LocalDataBiometrics` without receiving the database key. See [encryption](../../../docs/encryption.md).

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
    subgraph :feature
        subgraph :feature:security
            :feature:security:api
            :feature:security:impl
        end
    end

    subgraph :core
        :core:network
        :core:uikit
        :core:domain
        :core:security
        :core:common
        :core:data
        :core:auth
        :core:feature-api
    end

    :feature:security:impl --> :feature:security:api
    :feature:security:impl --> :core:network
    :feature:security:impl --> :core:uikit
    :feature:security:impl --> :core:domain
    :feature:security:impl --> :core:security
    :feature:security:impl --> :core:common
    :feature:security:impl --> :core:data
    :feature:security:impl --> :core:auth
    :feature:security:api --> :core:feature-api

    classDef android-library fill:#9BF6FF,stroke:#000,stroke-width:2px,color:#000;
```
