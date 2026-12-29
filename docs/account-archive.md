# Account status and archiving

**English** · [Русский](account-archive.ru.md)

How Finance Manager deletes or archives accounts, why accounts with transactions cannot be physically deleted and how the client and server preserve archived accounts in transaction history.

## Problem

Deleting an account with transactions would distort historical data and analytics.

- Archive accounts with transactions. They disappear from lists and pickers but retain their name and currency for historical records.
- Physically delete accounts without transactions.
- Archiving is irreversible.

An account status mirrors the server model and leaves room for future support for hidden accounts.

## Source-of-truth contract

`FinanceManagerBackend` returns `status` as an `EStatus` enum, serialized by name through `JsonStringEnumConverter`.

```
Active    // visible and available for transactions
Hidden    // hidden from lists, available for transactions (reserved)
Deleted   // archived, excluded from lists and new transactions, retained for history
```

Endpoints under `/api/v1/account`:

| Method | Behavior |
|---|---|
| `GET /account` | Returns accounts with `status != Deleted`. The server excludes archived accounts. |
| `GET /account/{id}` | Returns any status for historical lookups. |
| `POST` / `PUT` | The body omits `status`. Sending an archived account through `PUT` would reset it to `Active`. |
| `DELETE /account/{id}` | Physically deletes accounts without transactions. Sets `status = Deleted` otherwise. Both return `200 OK`. |

Both actions use `DELETE`. The server decides which applies.

## Client model

The offline-first client mirrors the enum. Room remains the source of truth.

- `core:domain` defines [AccountStatus](../core/domain/src/main/java/soft/divan/financemanager/core/domain/model/AccountStatus.kt) with `Active`, `Hidden` and `Deleted`. `fromWire(raw)` maps unknown or empty values to `Active` to keep legacy accounts visible. `Account.status: AccountStatus` holds the result.
- `core:database` stores the name in `AccountEntity.status: String`. It has no dependency on `core:domain`. As with `TransactionEntity.type`, the data layer converts strings and enums. Adding this field required a schema version bump. See [database](bd.md).
- `core:data` uses `AccountDto.status: String`, `fromWire` on reads and `.name` on writes. `UpdateAccountRequestDto` omits status.

```
DTO(status: String "Active"/"Hidden"/"Deleted")
   │  AccountStatus.fromWire(...).name
   ▼
AccountEntity(status: String)   ← SSOT (Room)
   │  AccountStatus.fromWire(status)
   ▼
Account(status: AccountStatus)  → presentation
```

All layers use `status == Deleted` for archived accounts. `Hidden` is currently visible. See [Hidden status](#hidden-status).

## Deletion and archiving flow

`AccountRepositoryImpl.delete(id)` checks local transactions for immediate offline feedback and the dialog text. Both cases issue `DELETE`. The local status determines what happens after acknowledgement.

```mermaid
flowchart TD
    A["delete(id)"] --> B{"transactions?\n(locally)"}
    B -- "no" --> C["keep status,\nsyncStatus = PENDING_DELETE"]
    B -- "yes"  --> D["status = Deleted,\nsyncStatus = PENDING_DELETE"]
    C --> E["outbox → DELETE /account/{id}"]
    D --> E
    E --> F{"status == Deleted?"}
    F -- "no" --> G["delete local row"]
    F -- "yes"  --> H["keep row\n(SYNCED) — ghost"]
```

- **Lists and pickers.** [AccountRepositoryImpl.getAll()](../core/data/src/main/java/soft/divan/financemanager/core/data/repository/AccountRepositoryImpl.kt) excludes `Deleted` and `PENDING_DELETE`. Archived accounts disappear immediately.
- **History and analytics.** Transactions remain in Today, History and Analysis, preserving past totals. [GetTransactionsByPeriodUseCaseImpl](../core/domain/src/main/java/soft/divan/financemanager/core/domain/usecase/impl/GetTransactionsByPeriodUseCaseImpl.kt) uses `AccountRepository.getAllIncludingArchived()` to include all local accounts. Using `getAll()` would hide transactions with their accounts.
- **Sync.** After a successful `DELETE`, [AccountOutboxSender](../core/data/src/main/java/soft/divan/financemanager/core/data/outbox/impl/AccountOutboxSender.kt) keeps `Deleted` rows and marks them `SYNCED`. It removes ordinary rows. If `serverId == null`, it applies the same local rule without a network call.
- **Pull.** `GET /account` excludes archived accounts, so the ghost remains local with the correct name.

## Ghost accounts in transaction history

The picker excludes archived accounts. Existing transactions remain accessible and editable.

- If an archived account is missing from the picker, `TransactionViewModel` retrieves it via `GetAccountByIdUseCase`. Both `getByLocalId` and `GET /{id}` include archived accounts.
- `Account.toUi()` sets `archived = status == Deleted`. The screen marks the account name as archived. New transactions cannot select it.

## Adaptive delete dialog

`feature:account:impl` displays [DeleteAccountDialog](../feature/account/impl/src/main/java/soft/divan/financemanager/feature/account/impl/precenter/screens/DeleteAccountDialog.kt). `HasAccountTransactionsUseCase` uses `TransactionRepository.hasTransactions` and stores the result in `AccountUiState.Success.hasTransactions`.

- With transactions, the dialog asks whether to archive and explains that transactions stay in history.
- Without transactions, it asks whether to delete permanently.

## Hidden status

`Hidden` is reserved on both client and server. Hiding an account from lists while allowing transactions requires different filters for account lists and pickers. Today `Hidden` is visible and only `Deleted` is a ghost. See [FM-130](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/130).

## Key files

| Layer | File | Role |
|---|---|---|
| domain | `core/domain/.../model/AccountStatus.kt` | Enum and `fromWire` |
| domain | `core/domain/.../model/Account.kt` | `status: AccountStatus` |
| domain | `core/domain/.../repository/TransactionRepository.kt` | `hasTransactions` |
| domain | `core/domain/.../usecase/GetAccountByIdUseCase.kt` | Unfiltered lookup by ID |
| domain | `core/domain/.../repository/AccountRepository.kt` | `getAll` and `getAllIncludingArchived` |
| domain | `core/domain/.../usecase/impl/GetTransactionsByPeriodUseCaseImpl.kt` | Transactions for all accounts including archived |
| data | `core/data/.../dto/AccountDto.kt` | Wire `status` |
| data | `core/data/.../mapper/AccountDataMapper.kt` | String and enum mapping |
| data | `core/data/.../repository/AccountRepositoryImpl.kt` | `delete`, `getAll` filter and `getAllIncludingArchived` |
| data | `core/data/.../outbox/AccountOutboxSender.kt` | Retain archived records or delete after server response |
| database | `core/database/.../entity/AccountEntity.kt` | `status: String` |
| feature | `feature/account/impl/.../HasAccountTransactionsUseCase.kt` | Dialog flag |
| feature | `feature/account/impl/.../screens/DeleteAccountDialog.kt` | Adaptive dialog |
| feature | `feature/transaction/impl/.../mapper/AccountPresenterMapper.kt` | `archived = status == Deleted` |

## See also

- [Local database](./bd.md) — schema, versions and migrations.
- [Synchronization](./synchronization.md) — background work.
- [DomainResult and errors](./domain-result.md) — results and domain errors.
