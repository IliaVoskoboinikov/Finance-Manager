# Synchronization idempotency — ACK, deduplication and read-back

**English** · [Русский](idempotency.ru.md)

How clients retry operations without corrupting financial data.

See [Outbox](./outbox.md), [Synchronization](./synchronization.md) and [Post-commit sync](./post-commit-sync.md).

## Glossary

### ACK (acknowledgement)

An **ACK** confirms that the server received and processed the request. For `POST /transaction`, HTTP `200/201` also carries the server entity with `id`, `createdAt` and `updatedAt`.

An **ACK can be lost** after the server successfully applies a request. A network interruption, timeout or process death can prevent the client from receiving the response. The client sees the same error when the request never reaches the server.

```mermaid
sequenceDiagram
    participant C as Client
    participant S as Server

    C->>S: POST /transaction
    S->>S: created transaction,<br/>updated balance ✅
    S--xC: 201 Created (response lost) ❌
    Note over C: client assumes failure<br/>entry remains PENDING_CREATE
    C->>S: POST /transaction (retry)
    Note over S: without idempotency this would duplicate<br/>the transaction and balance change
```

A lost ACK is the main reason a correct client might send the same creation request twice. Idempotency addresses this case.

### Idempotency

An operation is idempotent when repeating it with the same input leaves the system in the same state as applying it once. `f(f(x)) == f(x)`.

HTTP defines `GET`, `PUT` and `DELETE` as idempotent. `POST` can create a new entity on every retry without additional protection.

The backend updates the account balance by a delta (`Balance += amount` when creating a transaction). A duplicate transaction applies the amount twice and corrupts the balance.

### Deduplication

The server recognizes repeated delivery of the same logical operation and skips the second application. A stable idempotency key identifies the operation across attempts.

| Method | How it works | Server requirement |
|---|---|---|
| `Idempotency-Key` header (Stripe style) | Client sends a UUID in the header. The server stores `key → response` and replays the saved result. | Key storage and middleware |
| Client-generated ID (upsert by ID) | Client generates an entity `id` and sends it in the body. The primary key enforces uniqueness. | Accept client IDs |

Finance Manager uses both for different purposes. Today the server deduplicates by the client-generated entity ID through the table's primary key. This requires no separate key store.

Every mutation also carries `Idempotency-Key`, which the server currently ignores. A create and later edit share the same entity ID. If the server treated every repeated ID as a duplicate creation, it could discard the edit. The header identifies the operation and distinguishes these changes.

For now the edit uses `PUT` at the entity address. The client already supplies the operation key to support future server deduplication.

## Client implementation

### 0. Two identifiers for entities and transactions

An outbox entry stores both identifiers.

| Field | Identifies | Source | Destination |
|---|---|---|---|
| `entityLocalId` | Entity being changed | Domain row's `localId` | `id` in `POST` body or path in `PUT` and `DELETE` |
| `idempotencyKey` | Specific change | New UUID per enqueue | `Idempotency-Key` header |

[OutboxEnqueuer](../core/data/src/main/java/soft/divan/financemanager/core/data/outbox/OutboxEnqueuer.kt) generates the key once and stores it with the entry. Every attempt reuses it so the server can recognize retries. Distinct changes to one entity have distinct keys so an edit remains distinguishable from a creation retry.

Read-back is a safe `GET` and needs no key.

### 1. Stable key: `id = localId`

Room assigns each entity a UUID `localId` once at creation. It survives application restarts and becomes the server `id`.

| Mapper | Request |
|---|---|
| [TransactionEntity.toDto](../core/data/src/main/java/soft/divan/financemanager/core/data/mapper/TransactionDataMapper.kt) | `id = localId` in `POST /transaction` |
| [Account.toDto and AccountEntity.toDto](../core/data/src/main/java/soft/divan/financemanager/core/data/mapper/AccountDataMapper.kt) | `id = localId` in `POST /account` |

Generating an ID per HTTP attempt would make retries look like distinct entities. After synchronization `serverId == localId` for new records.

### 2. Server deduplication

The server accepts the client `id` and enforces uniqueness with the primary key. Repeated `POST` with the same ID returns an already-exists error without creating another row or applying the amount twice.

### 2a. Client guarantees and server payload checks

The server should compare payloads as well as keys. Otherwise a different body under the same key could be silently treated as completed. The client must always send the same body for a given key. [OutboxPayloadContractTest](../core/data/src/test/java/soft/divan/financemanager/core/data/outbox/OutboxPayloadContractTest.kt) verifies two properties.

| Property | Mechanism |
|---|---|
| The body is a snapshot | `payload` is serialized at enqueue time. Later edits cannot change it. |
| The key and body stay together | Both fields belong to the same `outbox` row and remain unchanged after insertion. |

Retries are byte-for-byte identical. Every new operation has its own row and key.

### 3. Read-back after an ambiguous request

Deduplication protects server data but the client can remain stuck in `PENDING_CREATE` after a lost ACK. A failed create triggers read-back by `localId` via `GET /transaction/{id}` or `GET /account/{id}`.

```mermaid
flowchart TD
    A[POST create] --> B{Success?}
    B -->|yes| C[serverId := localId,<br/>syncStatus = SYNCED]
    B -->|no| D{Network blocked?<br/>guest / no session}
    D -->|yes| E[keep PENDING_CREATE,<br/>retry after login]
    D -->|no| F[GET by localId — read-back]
    F --> G{Record found?}
    G -->|yes| C
    G -->|no| H[keep PENDING_CREATE,<br/>background sync retries]
```

If the server has the record, creation succeeded. Read-back handles timeouts, dropped connections and already-exists errors without relying on the error format.

The client-generated UUID proves that the original `POST` reached the server. A later change from another device could alter the contents. Treating that difference as failure would lead to repeated retries and eventual dead letter. Resolve those changes with last-write-wins by `updatedAt`.

Server-side payload verification answers a different question: whether a request matches an earlier request with the same key. See section 2a and server requirement 1.

See [TransactionOutboxSender](../core/data/src/main/java/soft/divan/financemanager/core/data/outbox/impl/TransactionOutboxSender.kt) and [AccountOutboxSender](../core/data/src/main/java/soft/divan/financemanager/core/data/outbox/impl/AccountOutboxSender.kt).

### 4. Recognizing unconfirmed records on pull

After ACK loss the server record has `id == localId`, while the local record is `PENDING_CREATE` with `serverId = null`. Matching only by `serverId` would insert a second local transaction with a fresh ID. Both the UI and analytics would count it twice.

```sql
SELECT * FROM transactions
WHERE serverId IN (:ids) OR (localId IN (:ids) AND serverId IS NULL)
```

The first condition matches synced records. The second matches unconfirmed local records. `serverId IS NULL` prevents accidental matches against unrelated confirmed records. The result map uses `serverId ?: localId`.

`getBySyncIds` in [TransactionDao](../core/database/src/main/java/soft/divan/financemanager/core/database/dao/TransactionDao.kt) and [AccountDao](../core/database/src/main/java/soft/divan/financemanager/core/database/dao/AccountDao.kt) supports `pullFromRemoteForAccount` and `performPull`.

The ID list appears twice, consuming two bind variables per ID. SQLite on API 26–30 allows 999. Split the list in the local data source (`SYNC_IDS_CHUNK_SIZE`). Abort the pull on local read failure to avoid inserting every server row as a duplicate.

> Pull precedes push, so the client often sees a record before push can confirm it.

### 5. Idempotent deletion: 404 means success

Deletion aims for absence. A `404` on `DELETE` means that the record is already gone, often after a lost ACK. Remove the local record or archive the account instead of leaving `PENDING_DELETE` indefinitely.

[OutboxCallOutcome.kt](../core/data/src/main/java/soft/divan/financemanager/core/data/outbox/OutboxCallOutcome.kt) uses HTTP codes to distinguish server failure from rejected data.

| Response | Interpretation |
|---|---|
| `404` on `DELETE` | Success, record absent |
| `401` | Expired session. Skip read-back and preserve the attempt. |
| `5xx` or network failure | Retry with backoff |
| Other `4xx` | Terminal failure, move to dead letter |

## Two levels of retry

| Level | Component | Trigger | Delay |
|---|---|---|---|
| Transport | [RetryInterceptor](../core/network/src/main/java/soft/divan/financemanager/core/network/interceptor/RetryInterceptor.kt) (OkHttp) | `5xx`, up to three retries | Exponential backoff with equal jitter |
| Queue | [OutboxProcessor](../core/data/src/main/java/soft/divan/financemanager/core/data/outbox/OutboxProcessor.kt) | Unconfirmed operation | Exponential backoff up to `MAX_ATTEMPTS`, then dead letter |

Both levels reuse the same `id`. `RetryInterceptor` resends the original request object and Room retains `localId`. The test `resends the same body on every retry…` covers this invariant.

The application interceptor retries only `5xx` and returns `4xx` immediately. It is installed only on the main client. Login and refresh have no transport retries.

Duplicate creation currently returns `5xx` through the global error handler. The interceptor exhausts its retries before read-back marks the record `SYNCED`. This overhead is limited to one sync cycle per record.

## Guarantees and limitations

- Repeated creation does not duplicate server rows or balance changes.
- Read-back eventually recognizes applied operations with lost ACKs.
- Pull recognizes unconfirmed local creations and avoids duplicate rows.
- Repeated deletion succeeds.

`UPDATE` sends absolute values and is inherently idempotent. Read-back costs one extra request only on failure. Offline it fails quickly and leaves the entry pending.

WorkManager provides delivery through periodic pushes. Idempotency provides one effect. The resource ID currently handles create, update and delete. The server ignores `Idempotency-Key` for now. Operations without a resource ID, such as future transfers, will need this header.

## Server requirements

Read-back and `404` handling work with the existing server. The following proposed improvements address overhead and edge cases, in order of practical value. The original analysis checked backend source and client tests.

### Existing server behavior

- `BaseCreateRequest.Id` is `Guid?`. The controller generates `Guid.NewGuid()` only for `Guid.Empty`. `UUID.randomUUID()` supplies a valid GUID.
- `ConfigureExceptionHandlers` places `GlobalExceptionHandler` last so `ValidationExceptionHandler` returns `400` with `errors` first.
- Keep `400` for unknown `AccountId`. `TransactionValidator` checks accounts and categories. Since the client sends the account first, this indicates a real inconsistency and belongs in dead letter. Do not mask it as `5xx` or success.
- `ReplaceAccountAmountAsync` reverses the old value and applies the new one. On repeat, the saved value already matches, so the net balance change is zero.

### 1. Avoid `5xx` for duplicate requests

`EntityRepository.CreateAsync` throws `EntityExistsException` for an existing `Id`. `GlobalExceptionHandler` returns `500`. `RetryInterceptor` retries three times with delays up to eight seconds, costing four calls and roughly 14 seconds. Only read-back reveals success.

Return the existing entity with `200` or respond with `409`.

1. Return before `UpdateAccountAmountAsync`. Repeating `Balance += amount` would corrupt the balance. Today the exception prevents a second update.
2. Compare payloads. Matching content returns `200` and the existing entity. Mismatches return `409`. Current read-back only verifies existence and would miss a mismatch. Ship both changes together.

**Check account IDs before names.** `AccountController.CreateAsync` currently checks name uniqueness before the repository checks the ID.

```
1. Validation
2. Name check → if (entityWithName != null) return Conflict();   ← Runs first
3. if (entity.Id == Guid.Empty) entity.Id = Guid.NewGuid();
4. accountRepository.CreateAsync(entity)                             ← ID check here
```

A repeated account creation returns `409` on the name before reaching `CreateAsync`. The controller must recognize the already-applied request before checking whether another account owns the name.

### 1a. Update account balances atomically

`AccountTransactionService.UpdateAccountAmountAsync` reads an account, updates `account.Balance += transaction.Amount` in memory and writes it back. PostgreSQL uses READ COMMITTED and the schema has no concurrency tokens.

Two requests can read 1000, add 100 and 200 respectively and leave 1100 or 1200 instead of 1300. Client serialization reduces the risk but background and immediate sends can overlap. Independent queue groups increase concurrency.

Use `UPDATE accounts SET balance = balance + @delta WHERE id = @id` in a single statement, `SELECT ... FOR UPDATE` or `rowversion` with transaction retry. `SERIALIZABLE` without retries merely substitutes serialization errors for lost updates. This issue can directly corrupt balances.

### 2. Handle domain exceptions

Only `ValidationExceptionHandler` and `GlobalExceptionHandler` exist. Unhandled `EntityExistsException` and `EntityNotFoundException` become `500`, making the queue spend all eight attempts on terminal failures.

Map `EntityExistsException` to `409` and `EntityNotFoundException` to `404`. Reserve `5xx` for genuine failures. Avoid exposing `exception.Message` in `Detail`.

### 3. Atomic deduplication

`CreateAsync` calls `AnyAsync` before `AddAsync`. Concurrent retries can both pass the check, then one fails on the primary key at `SaveChangesAsync`. This is possible when a request outlives the five-minute queue lease.

Handle uniqueness violations from `DbUpdateException` with the idempotent response from section 1. Rely on the primary key rather than the preliminary check.

### 4. Missing record on `DELETE` — success instead of `404`

The controller returns `NotFound()`. The client treats `404` as success. Return `204` because the resource is already absent.

### 5. `PUT` overwrites `CreatedAt`

`UpdateAsync` creates an entity via `request.Adapt<Transaction>()`. `Transaction.CreatedAt` defaults to `DateTimeOffset.UtcNow` and `UpdateTransactionRequest` omits it. `context.Update(entity)` marks all fields modified. The next pull shows the edit time as the creation date. Preserve the original `CreatedAt` or update only changed fields.

### 6. Additional details

- `AccountController.CreateAsync` returns `Conflict()` for duplicate names. `AccountOutboxSender.create` uses read-back before dead letter. Distinguish name conflicts from the same ID.
- `BeginTransaction` returns an `IDbContextTransaction` without `using`. Exceptions rely on `DbContext` scope disposal for rollback. Make disposal explicit.
- Mapster maps `BaseCreateRequest.Id → Transaction.Id` by name. Explicit configuration is commented out as `todo` in `MapsterConfiguration`. Add a test for this critical mapping.
- `idempotency_keys` becomes essential for operations without a resource ID, e.g. transfers affecting two accounts. Store the key, user ID, body hash and response snapshot for one day, longer than the client's one to two hours. Persist the key in the same transaction as the effect to avoid dual writes. A different body under the same key requires `409`. An in-progress request requires `503` with `Retry-After` because all `4xx` except `401` are terminal.
- Optimistic locking (`rowversion` or `If-Match`) could prevent silent overwrites between devices. Today `UpdatedAt` determines last-write-wins.

### Contract changes for shared keys

The client sends a header and the server may ignore it. Reading it requires separate server work.

| Operation | Current deduplication | Contract |
|---|---|---|
| `CREATE` | Body `id` as primary key | `BaseCreateRequest.Id` |
| `UPDATE` | `PUT /{id}` with absolute values | URL ID |
| `DELETE` | `DELETE /{id}` | URL ID |

Section 1 compares payloads by resource ID independently of `Idempotency-Key`. A resource ID alone cannot distinguish creation retries from other operations on the same row. The operation key also distinguishes edits in logs and dead letters.

The first operation without a single resource ID, such as a transfer, requires `idempotency_keys` and middleware that returns the saved response before executing business logic. Ordering barriers and atomic acknowledgement do not require contract changes.

## References

- Stripe API — Idempotent requests: https://docs.stripe.com/api/idempotent_requests
- Stripe blog — Designing robust and predictable APIs with idempotency: https://stripe.com/blog/idempotency
- Brandur Leach — Implementing Stripe-like Idempotency Keys in Postgres: https://brandur.org/idempotency-keys
- MDN — Idempotent: https://developer.mozilla.org/en-US/docs/Glossary/Idempotent
