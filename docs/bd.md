# Local database

**English** · [Русский](bd.ru.md)

The local database stores financial data offline and supplies `core:data`. It holds accounts, income and expense categories, transactions, synchronization state and local [form drafts](./form-drafts.md). The model separates `localId` and `serverId` for offline work followed by synchronization.

---

## Entities and relationships

```mermaid
erDiagram
    ACCOUNT {
        string localId PK
        string serverId
        string name
        string balance
        string currencyId
        string createdAt
        string updatedAt
        string syncStatus
    }

    CATEGORY {
        string id PK
        string createdAt
        string updatedAt
        string name
        string emoji
        boolean isIncome
    }

    TRANSACTION {
        string localId PK
        string serverId
        string accountLocalId
        string categoryId
        string currencyId
        string amount
        string transactionDate
        string comment
        string createdAt
        string updatedAt
        string syncStatus
    }

    ACCOUNT ||--o{ TRANSACTION: "localId → accountLocalId"
    CATEGORY ||--o{ TRANSACTION: "id → categoryId"
```

## Decisions and rationale

Room entities deliberately omit `@ForeignKey` and `@Index`. Relationships are logical.

- Offline transactions reference an account through `accountLocalId`. An offline account may still lack `serverId`. Enforced foreign keys would complicate these intermediate states.
- Soft deletion sets `syncStatus = PENDING_DELETE` until server confirmation.
- Code handles synchronization order (categories → accounts → transactions) and last-write-wins conflict resolution.

Repositories and sync managers maintain integrity. As transaction volume grows, indexes such as `transactions(accountLocalId, transactionDate)` and `transactions(serverId)` may help. Adding them requires a schema version bump.

## Limitations

- **Supported versions.** Room 2.8.4 supports [schemas 9–12](../core/database/schemas). Schema 9 was exported through KSP from `faeb2cc1`. Version 10 keeps `accountLocalId` and removes the `accountServerId` copy. Automatic migration 9 → 10 preserves accounts, transactions and the queue. Versions before 9 and downgrades lack migration paths. Room preserves the file when opening fails.
- **Migration 10 → 11** adds the draft table and preserves existing data.
- **Migration 11 → 12** adds `moneyCurrencyId` to `form_drafts`. The field stays empty for older rows because the original input currency is unknown.
- **Preview v.0.2.0 uses unencrypted SQLite schema 4.** There is no automatic SQLCipher import. Before upgrading, manually record accounts, balances and history in a safe place and verify totals. If those records are needed, postpone the upgrade. A missing keyset opens recovery. Restarting cannot convert the file. Reset permanently deletes the records.
- **Category seeding.** `SeedDatabaseCallback` inserts 24 `DefaultCategories` at creation. Their IDs match server GUIDs, allowing sync to update existing rows and guest transactions to reference known categories after sign-in. Previously `category_db.db` was an asset older than the schema. Destructive migration discarded it, leaving fresh installations without categories ([FM-128](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/128)).

## Related tasks

| Task | Scope |
|---|---|
| [FM-107](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/107) | Room migrations and `MigrationTestHelper` instead of destructive migration |
| [FM-199](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/199) | Freeze v1 schema before release |
| [FM-106](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/106) | Indexes for `transactions` |

## Key files

| File | Role |
|---|---|
| `core/database/.../db/FinanceManagerDatabase.kt` | `@Database` entities and schema version |
| `core/database/.../entity/*Entity.kt` | Room entities for account, category, transaction and currency |
| `core/database/.../holder/SqlCipherDatabaseFactory.kt` | Open encrypted SQLCipher database |
| `core/database/.../db/DatabaseDefaults.kt` | Shared builder settings and seeding |
| `core/database/.../seed/DefaultCategories.kt` | Categories with server GUIDs |
| `core/database/.../seed/SeedDatabaseCallback.kt` | Seeding on creation |
