# `:core:data`

**English** · [Русский](README.ru.md)

## Responsibility

The data layer implements repositories from `core:domain`, local and remote sources, Entity/DTO ↔ Domain mapping, pull synchronization with last-write-wins, the outbox and transactions.

When a database file exists without a keyset, `LocalDataVault` preserves it and returns `KeyLost`. See [upgrade limits](../../docs/bd.md).

`safeApiCall` and `safeDbCall` propagate `CancellationException` without logging to `ErrorLogger`. Other exceptions still map to domain errors.

## Synchronization directions

Pull managers (`sync/`) fetch server data. Repositories queue writes in `outbox/` in the same transaction as the data change. `OutboxProcessor` handles sending, retries and dead letters. See [outbox](../../docs/outbox.md) and [idempotency](../../docs/idempotency.md).

Account and transaction pulls serialize merges to prevent concurrent read-then-insert operations duplicating a server row. Transaction pulls wait for a shared merge lock because requests may cover different periods. See [synchronization](../../docs/synchronization.md).

## Transactions and post-commit sync

`TransactionRunner` (`RoomTransactionRunner` and `rollbackOnError()`) makes multi-step local operations atomic. Network writes triggered inside a transaction wait for commit and are discarded on rollback. Use `AppCoroutineContext.launchSync` instead of `launch` in suspend repository methods. See [post-commit sync](../../docs/post-commit-sync.md).

## Database keys and access

`vault/` connects `:core:security` keys to `:core:database`.

- `LocalDataVault` handles first launch (new DEK, L1), opening, PIN locking and crypto-erasure. `PinUnlocker` counts attempts. `BiometricVault` stores the biometric copy. `ProtectionLevelSwitcher` changes the level and PIN.
- `VaultCore` serializes key operations, manages `LocalDataState` and data generation (incremented on each wipe), and replaces keysets by verifying, writing atomically and deleting old Keystore keys.
- `CryptoShredCleanupManager` erases the key and database file during sign-out instead of deleting rows.
- `LocalDataAccessRepositoryImpl` supports recovery and wipe with sign-out. `DataProtectionRepositoryImpl` drains the outbox before switching to PIN.

Data sources and `RoomTransactionRunner` obtain the database for each call through `DatabaseHolder` from `LocalDataModule`. Pull managers, `CategoryRepositoryImpl.getByType` and `OutboxProcessor` use `DataGenerationGuard` to keep late responses out of a new database after sign-out and wipe. See [encryption](../../docs/encryption.md).

## Form drafts

`FormDraftRepositoryImpl` stores input in SQLCipher through `DatabaseHolder`.
The mapper stores the input currency separately from the selected account currency.
`TransactionRunner` updates the record and replaces its draft with a completion marker
in a single transaction. See [form drafts](../../docs/form-drafts.md).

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
    :core:data --> :core:common
    :core:data --> :core:logging-error
    :core:data --> :core:database
    :core:data --> :core:domain
    :core:data --> :core:network
    :core:data --> :core:auth
    :core:data --> :core:security
    classDef android-library fill: #9BF6FF, stroke: #000, stroke-width: 2px, color: #000;
```

## Offline demo

Offline demo reads stay local and operations bypass the outbox. The public package accepts only USD when saving an account or transaction.
