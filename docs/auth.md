# Authentication and session management

**English** · [Русский](auth.ru.md)

How Finance Manager manages user sessions and JWTs, including state transitions, network requests, token storage and navigation.

## Goals

- Share a single session state across UI, navigation and networking.
- Make the current token available synchronously to interceptors without reading DataStore on each request.
- Block guests and unauthenticated users from business APIs.
- On session expiry, including during background sync, clear tokens and private data and return to sign-in.
- Keep tokens encrypted on disk.

## Overview

`:core:auth` owns the session. Several modules participate.

- `:core:auth` — `AuthStateHolder`, token and status storage, `AuthManager` for refresh, `TokenAuthenticator`, `GuestAccessInterceptor` and `AuthApiService`.
- `:core:security` — `CryptoManager` encrypts tokens.
- `:core:network` — OkHttp/Retrofit configuration and `AuthInterceptor`.
- `:core:data` — `AuthRepositoryImpl` calls the auth API and sends events to the state machine.
- `:feature:auth:impl` — sign-in and profile screens and `AuthViewModel`.
- `:app` — `RootNavDisplay` and the root back stack.

```mermaid
flowchart TB
    subgraph FEATURE[":feature:auth:impl"]
      VM["AuthViewModel"]
    end

    subgraph DATA[":core:data"]
      Repo["AuthRepositoryImpl"]
    end

    subgraph AUTH[":core:auth"]
      Holder["AuthStateHolder\n(StateFlow + Mutex)"]
      Manager["AuthManager\n(refresh, single-flight)"]
      Store["Token/SessionLocalDataSource\n(DataStore)"]
    end

    subgraph SEC[":core:security"]
      Crypto["AndroidCryptoManager\n(AES/GCM, AndroidKeyStore)"]
    end

    subgraph NET[":core:network"]
      Main["main OkHttp/Retrofit\n(business API)"]
      Base["base OkHttp/Retrofit\n(AuthApiService only)"]
    end

    subgraph APP[":app"]
      Root["RootNavDisplay"]
    end

    DB[("Room\nDatabaseCleanupManager")]

    VM --> Repo
    Repo -->|"login / register / oauth / logout"| Base
    Repo -->|"sendEvent"| Holder
    Holder -->|"persistent copy"| Store
    Store -->|"encrypt / decrypt"| Crypto
    Holder -->|"clearUserData()"| DB
    Main -->|"currentSessionState()"| Holder
    Main -->|"401: TokenAuthenticator"| Manager
    Manager -->|"refresh"| Base
    Manager -->|"sendEvent"| Holder
    Root -->|"observeStatus()"| Holder
```

## 1. Status and models

### `AuthStatus`

The UI and navigation observe `AUTHORIZED`, `GUEST` and `UNAUTHORIZED`. DataStore persists this enum.

### `SessionState`

The status and tokens form a single atomic snapshot. An interceptor cannot see `AUTHORIZED` before the tokens are available.

- `Authorized(accessToken, refreshToken)` guarantees both tokens through the type.
- `Guest` keeps data on the device and blocks network access.
- `Unauthorized` means no session. This is the default before restoration.

### `AuthEvent`

Only `AuthStateProvider.sendEvent(...)` can change the session. Events include `OnLoginSuccess`, `OnLogout`, `OnSessionExpired`, `OnEnterAsGuest` and `OnClearData`.

Modules use `AuthStateProvider` for reactive `observeStatus()`, synchronous `currentStatus()` and `currentSessionState()` in interceptors, and `sendEvent(...)`.

## 2. State machine (`AuthStateHolder`)

`AuthStateHolder` is the singleton implementation of `AuthStateProvider` and the session source of truth. `GetAuthStatusUseCase` reads it directly.

### Principles

1. **Memory first.** Update `MutableStateFlow<SessionState>` first, then persist in DataStore, encrypt tokens with `CryptoManager` and clean up the database. Persistence is awaited inside `sendEvent`. When a guest signs in without merging, local data is wiped before switching sessions.
2. **Suspension.** The repository or `AuthManager` waits for all effects, including `DatabaseCleanupManager.clearUserData()`.
3. **Mutex.** Transitions run one at a time to prevent interleaved effects.
4. **Synchronous reads.** `currentStatus()` and `currentSessionState()` read thread-safe `StateFlow.value`. OkHttp gets tokens from memory without a dispatcher switch. `sendEvent` runs in the caller's context (`viewModelScope` or the authenticator's `runBlocking`). Cold-start restoration runs on `Main.immediate` in `@ApplicationScope`.
5. **Cold start.** The default `Unauthorized` state does not reflect the persisted session during restoration. `observeStatus()` waits for restoration before emitting to prevent a false redirect. Synchronous reads wait once through `runBlocking` on OkHttp background threads. Never call them on the main thread during restoration. Blocking it would prevent `Main.immediate` from completing.
6. **Fail closed.** Restore `AUTHORIZED` as `Unauthorized` if either token is unavailable after a decryption failure or interrupted write.

### State diagram

The machine accepts every event from every state. The diagram shows transitions used by the app.

```mermaid
stateDiagram-v2
    [*] --> Unauthorized : no session or token decryption failed
    [*] --> Guest : restored from DataStore
    [*] --> Authorized : restored from DataStore

    Unauthorized --> Authorized : OnLoginSuccess
    Guest --> Authorized : OnLoginSuccess
    Authorized --> Authorized : OnLoginSuccess (refresh)
    Unauthorized --> Guest : OnEnterAsGuest
    Authorized --> Guest : OnLogout(shouldClearData = false)
    Authorized --> Unauthorized : OnLogout(shouldClearData = true)
    Authorized --> Unauthorized : OnSessionExpired
```

### Transition matrix

| Event | Sender | Result | Side effects |
|---|---|---|---|
| `OnLoginSuccess` | `AuthRepositoryImpl` for login, registration and Yandex, `AuthManager` for refresh | `Authorized` | If previously `GUEST` and `shouldMergeData = false`, call `clearUserData()` first. Save tokens and `AUTHORIZED` in DataStore. |
| `OnLogout(shouldClearData)` | `AuthRepositoryImpl.logout` | `true` → `Unauthorized`, `false` → `Guest` | Always delete tokens. On `true` also call `clearUserData()`. Persist status. |
| `OnSessionExpired` | `AuthManager` after 401/403 on refresh | `Unauthorized` | Delete tokens, call `clearUserData()` and persist `UNAUTHORIZED`. |
| `OnEnterAsGuest` | `AuthRepositoryImpl.loginAsGuest` | `Guest` | Delete tokens and keep local data. |
| `OnClearData` | `AuthRepositoryImpl.clearUserData` | Unchanged | Only `DatabaseCleanupManager.clearUserData()`. |

`clearUserData()` removes transactions and accounts while retaining the system categories from the prepopulated database.

### Merging guest data at sign-in

1. Record whether the user was a guest.
2. Send `OnLoginSuccess(shouldMergeData = true)`. The session becomes `Authorized` and local data remains.
3. Show the merge dialog for former guests. Declining sends a separate `OnClearData` event.
4. Perform initial synchronization (`SyncCoordinator.syncAll()`), then navigate to the main screen.

Refresh also sends `OnLoginSuccess` with `shouldMergeData = true`. The status remains `AUTHORIZED`, so `observeStatus()` emits nothing due to `distinctUntilChanged`.

## 3. Network layer

### Two OkHttp clients and two Retrofit instances

`NetworkProviderModule` in `:core:network` builds both clients.

1. The main client handles business APIs. It chains `NetworkConnectionInterceptor` → `GuestAccessInterceptor` → `AuthInterceptor` → `RetryInterceptor` (5xx retries) → logging, with `TokenAuthenticator` and HTTP caching.
2. The base client (`@BaseRetrofitQualifier`) serves `AuthApiService` only (`api/v1/auth/register`, `login`, `oauth/yandex`, `refresh` and `logout`). It checks connectivity and logs without authorization interceptors.

The base client prevents recursion. A 401 on `refresh` through the main client would invoke `TokenAuthenticator` again while the refresh already holds its `Mutex`. Login and registration also require access from `GUEST` and `UNAUTHORIZED`, which the main client's `GuestAccessInterceptor` blocks.

```mermaid
flowchart LR
    subgraph MAIN["main client: all APIs except auth"]
      direction LR
      N1["NetworkConnection"] --> G["GuestAccess"] --> A["AuthInterceptor"] --> R["Retry (5xx)"] --> L1["Logging"]
    end

    subgraph BASE["base client: AuthApiService"]
      direction LR
      N2["NetworkConnection"] --> L2["Logging"]
    end

    L1 --> S1(["server"])
    S1 -.->|"401"| TA["TokenAuthenticator"]
    TA -.->|"same request with new token"| S1
    TA -->|"refresh"| N2
    L2 --> S2(["server: api/v1/auth/*"])
```

OkHttp retries the request from `TokenAuthenticator` in follow-up processing after the application interceptors. `AuthInterceptor` therefore cannot overwrite the new header.

### `GuestAccessInterceptor`

Only `AUTHORIZED` passes. `GUEST` throws `GuestModeNetworkBlockedException` and `UNAUTHORIZED` throws `UnauthorizedNetworkBlockedException`. Both extend `IOException` so OkHttp and Retrofit propagate them. `safeApiCall` in `:core:data` maps them to `DomainError.GuestModeBlocked` and `DomainError.Unauthorized`. Guest mode also blocks sync.

`X-Allow-Guest: true` permits public methods. No Retrofit interface currently uses it.

### `AuthInterceptor`

Read the access token from memory via `AuthManager.getAccessToken()` → `currentSessionState()` and add `Authorization: Bearer …`. No DataStore read or `runBlocking` is needed except the initial cold-start wait. Without a token, omit the header.

### `TokenAuthenticator` and token refresh

OkHttp invokes `TokenAuthenticator` for 401 on the main client. The synchronous `Authenticator` API requires `runBlocking` on an OkHttp thread. `Retry-Attempt` limits retries to five.

`AuthManager.refreshTokenIfNeeded(oldToken)` implements single-flight refresh. Under its `Mutex` it compares the failed request's token with the current one. A different token means a concurrent request already refreshed it.

```mermaid
sequenceDiagram
    participant OK as OkHttp (main client)
    participant TA as TokenAuthenticator
    participant AM as AuthManager
    participant SH as AuthStateHolder
    participant API as AuthApiService (base client)

    OK->>TA: 401 on request using token T
    TA->>AM: refreshTokenIfNeeded(T) via runBlocking
    Note over AM: Mutex: one refresh at a time
    AM->>SH: currentSessionState()
    alt session not Authorized
        AM-->>TA: null
    else another request already refreshed the token
        AM-->>TA: current token
    else current token is still T
        AM->>API: refresh(refreshToken)
        alt 2xx
            AM->>SH: sendEvent(OnLoginSuccess, shouldMergeData = true)
            AM-->>TA: new access token
        else 401 or 403
            AM->>SH: sendEvent(OnSessionExpired)
            AM-->>TA: null
        else IOException
            AM-->>TA: propagate exception, keep session
        else other errors
            AM-->>TA: null, keep session
        end
    end
    TA-->>OK: retry with new token or null (request ends with 401)
```

Only a 401 or 403 from `refresh` expires the session. A network failure must allow offline use.

The lock order is always `AuthManager.mutex` → `AuthStateHolder.mutex` via `sendEvent` during refresh. There is no reverse path.

## 4. Token storage and Keystore

### Data location

| DataStore | Keys | Contents |
|---|---|---|
| `token_preferences` | `access_token`, `refresh_token` | Encrypted tokens via `CryptoManager` |
| `session_preferences` | `auth_status` | Plaintext `AuthStatus` name, which is not secret |

### Encryption

`AndroidCryptoManager` in `:core:security` uses:

- `AES/GCM/NoPadding` with AES-256 keys in `AndroidKeyStore`.
- Separate aliases `access_token_alias` and `refresh_token_alias`, created on first use.
- A random 12-byte IV for each encryption and a 128-bit authentication tag. Storage contains Base64 of `IV ‖ ciphertext ‖ tag`.
- `setUserAuthenticationRequired(false)` for unattended background sync. StrongBox is not requested.

GCM rejects tampered or damaged ciphertext. Decryption failures count as missing tokens and restore `Unauthorized`. If a Keystore key is unavailable, `AndroidCryptoManager` recreates it. The old tokens can no longer be decrypted, effectively signing the user out.

### Protection and limitations

Non-exportable key material remains in the system Keystore, typically in a TEE, outside the application process. A copied DataStore file, backup or storage image cannot reveal tokens without the original device's key. On a new device the user sees the login screen.

Root access or code running under the app UID can still use the key through Keystore without user confirmation. Decrypted tokens also remain in process memory during a session (`SessionState.Authorized`). Encryption protects copied storage files against disclosure. It cannot secure a compromised device or process.

`:feature:security` also uses `CryptoManager` for the PIN hash.

## 5. Navigation and UI

`RootNavDisplay` in `:app` observes `GetAuthStatusUseCase` → `AuthStateProvider.observeStatus()`. See [Navigation 3](./navigation3.md#5-root-back-stack).

| Situation | Action |
|---|---|
| Splash ends with `UNAUTHORIZED` | `replaceAll(AuthKey)` |
| Splash ends with `AUTHORIZED` or `GUEST` | `replaceAll(MainKey)` |
| Login after initial sync or guest entry on `AuthKey` | `replaceAll(MainKey)` |
| Status becomes `UNAUTHORIZED` | `replaceAll(AuthKey)` via `LaunchedEffect` |
| Status becomes `GUEST` after logout without wipe | Keep navigation and local data |

Status changes drive root stack resets. Logout with cleanup and `OnSessionExpired` during background sync both replace the entire stack, including `MainKey` and its tabs, with sign-in. If the UI is absent, persisted `UNAUTHORIZED` sends the next splash to `AuthKey`.

Guest sign-in from Profile goes from `ProfileKey` to `ProfileAuthKey` inside the Settings tab. Success calls `back(from = ProfileAuthKey)` without resetting the root stack.

## Limitations

- `POST api/v1/auth/logout` uses the base client without `Authorization`. Local logout ignores the response. If server revocation requires a token, the server session stays open. See [FM-101](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/101).
- Refresh converts `null` tokens to `""` without checking emptiness. `AuthRepositoryImpl` rejects empty tokens on login. See [FM-173](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/173).
- The UI does not call `OnLoginSuccess` with `shouldMergeData = false`. It uses `OnClearData` for the guest merge decision. See [FM-102](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/102).

## Related tasks

See [open authentication issues](https://github.com/IliaVoskoboinikov/Finance-Manager/issues?q=is%3Aissue%20is%3Aopen%20label%3Aarea%3Aauth).

| Task | Scope |
|---|---|
| [FM-161](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/161) | Logout race restores previous user's data |
| [FM-162](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/162) | Guest merge dialog timing and dismissal |
| [FM-104](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/104) | Double-counting balances during guest merge |
| [FM-202](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/202) | Google Play account deletion requirement |

## Key files

| Module | File | Role |
|---|---|---|
| `core:auth` | `core/auth/.../domain/model/SessionState.kt` | SessionState and AuthEvent |
| `core:auth` | `core/auth/.../domain/model/AuthStatus.kt` | Session status |
| `core:auth` | `core/auth/.../domain/provider/AuthStateProvider.kt` | State machine contract |
| `core:auth` | `core/auth/.../data/provider/AuthStateHolder.kt` | Transitions, restoration and side effects |
| `core:auth` | `core/auth/.../data/authenticator/AuthManager.kt` | Single-flight refresh and `OnSessionExpired` |
| `core:auth` | `core/auth/.../data/authenticator/TokenAuthenticator.kt` | OkHttp 401 handling and retry limit |
| `core:auth` | `core/auth/.../data/interceptor/GuestAccessInterceptor.kt` | Network blocking for `GUEST` and `UNAUTHORIZED` |
| `core:auth` | `core/auth/.../data/api/AuthApiService.kt` | `api/v1/auth/*` endpoints |
| `core:auth` | `core/auth/.../data/source/impl/TokenLocalDataSourceImpl.kt` | Encrypted tokens in DataStore |
| `core:auth` | `core/auth/.../data/source/impl/SessionLocalDataSourceImpl.kt` | Status in DataStore |
| `core:auth` | `core/auth/.../di/AuthProviderModule.kt` | Base Retrofit service, authenticator and guest interceptor |
| `core:security` | `core/security/.../impl/AndroidCryptoManager.kt` | AES/GCM using `AndroidKeyStore` |
| `core:security` | `core/security/.../di/SecurityModule.kt` | `AndroidKeyStore`, `KeyGenerator` and `Cipher` |
| `core:network` | `core/network/.../di/NetworkProviderModule.kt` | Main and base OkHttp/Retrofit clients |
| `core:network` | `core/network/.../interceptor/AuthInterceptor.kt` | In-memory `Authorization: Bearer` |
| `core:data` | `core/data/.../repository/AuthRepositoryImpl.kt` | Auth API calls and state machine events |
| `core:data` | `core/data/.../util/safeCall/SafeApiCall.kt` | Guest and unauthorized blocks → `DomainError` |
| `core:database` | `core/database/.../util/DatabaseCleanupManagerImpl.kt` | Account and transaction cleanup |
| `feature:auth` | `feature/auth/impl/.../presenter/viewModel/AuthViewModel.kt` | Login, merge dialog, initial sync and logout |
| `app` | `app/.../di/AppModule.kt` | `@ApplicationScope` on `Main.immediate` |
| `app` | `app/.../presenter/navigation/RootNavDisplay.kt` | Reset root stack on status changes |
