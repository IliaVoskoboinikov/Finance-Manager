# `:core:database`

**English** · [Русский](README.ru.md)

## Responsibility

Local application database.

## Tables

| Table | Purpose |
|---|---|
| `transactions`, `account`, `category`, `currency` | Domain data. Room is the source of truth. |
| `outbox` | Outgoing operations with status, attempt count and request snapshot. |
| `form_drafts` | Account and transaction drafts in the same encrypted database. |

The same Room transaction records the domain change and its `outbox` entry atomically. See [outbox](../../docs/outbox.md) and [delivery guarantees](../../docs/idempotency.md).

## Encryption and access

SQLCipher always encrypts the database (`SqlCipherDatabaseFactory`, raw key `x'…'` via `RawKey`). The database can close for PIN locking, auto-lock or wiping. Access DAOs through `DatabaseHolder` (`RoomDatabaseHolder`).

- `withDatabase { }` holds a lease for a single operation.
- `observe { }` stays silent while closed and resubscribes on reopening.
- `bindToCurrentData { }` (`DataGenerationGuard`) binds operations to the current data. After `wipe()`, database access inside it raises `StaleDataException`. Sync uses it when sending a request without a lease and writing the response later.

The holder receives key bytes. `:core:data` manages the keys and provides the holder because it needs `@IoDispatcher`. See [encryption](../../docs/encryption.md).

## Schema and seed data

- `SeedDatabaseCallback` inserts `seed/DefaultCategories` with server GUIDs on creation. Categories are available on first launch, including offline guests.
- The production builder and matching test databases (`TestDatabaseFactory`) use `withAppDefaults()` for seeding. [Schemas 9–12](schemas) use migrations 9→10, 10→11 and 11→12. If no migration exists the file is preserved. See [upgrades](../../docs/bd.md).
- `DatabaseFiles` detects unencrypted databases from older builds.

> Every schema change, including a new table, requires a version bump (`@Database(version = …)`).

Period checks use the device time zone for the final day and exclude the following day.

Run instrumentation tests (`src/androidTest`) with SQLCipher using `./gradlew :core:database:connectedDebugAndroidTest`.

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
    :core:database 

    classDef android-library fill:#9BF6FF,stroke:#000,stroke-width:2px,color:#000;
```

## Sample data

Both `soft.divan.financemanager.demo` and `soft.divan.financemanager.demo.public` register the Room callback `DemoSeed`. On database creation it adds one USD account and 90 transactions over 178 days. It uses the 24 default categories. The balance derives from transactions. The outbox stays empty. The public demo uses a separate database with the same USD sample data.

Check isolation with `./gradlew :core:database:testDebugUnitTest --tests "*DemoSeedTest"`.
