# `:core:data`

При наличии файла базы без набора ключей `LocalDataVault` сохраняет файл и возвращает `KeyLost`. См. [ограничения обновления](../../docs/bd.md).

## Responsibility

Слой управления данными приложения: реализации репозиториев (`core:domain`), локальные и
удалённые data sources, маппинг Entity/DTO ↔ Domain, sync-менеджеры (pull с сервера,
last-write-wins), очередь исходящих операций и транзакционный механизм.

`safeApiCall` и `safeDbCall` пробрасывают `CancellationException` без записи в `ErrorLogger`.
Обработка остальных исключений и их преобразование в доменные ошибки сохраняются.

`TransactionRepositoryImpl.hasTransactions` и `AccountRepositoryImpl.delete` используют одну
проверку `TransactionLocalDataSource.hasTransactions`. Так предупреждение об архивации и
удаление счёта одинаково учитывают операции в `PENDING_DELETE`. При ошибке проверки
`safeDbCall` возвращает `DomainResult.Failure`, счёт и очередь исходящих операций не меняются.

## Направления синхронизации

Два направления разделены: **с сервера** — sync-менеджеры (`sync/`), **на сервер** — очередь
исходящих операций (`outbox/`). Репозитории не ходят в сеть при записи: они кладут операцию в
очередь той же транзакцией, что и сами данные, а `OutboxProcessor` отправляет её с повторами и
dead-letter. Дизайн — [docs/outbox.md](../../docs/outbox.md), гарантии от дублей —
[docs/idempotency.md](../../docs/idempotency.md).

Pull счетов и транзакций сериализован: параллельные слияния «прочитал → вставил» кладут одну
серверную запись дважды. Транзакции при этом не пропускают второй вызов (у вызовов разные
периоды), а ждут общий лок слияния. Подробности — [docs/synchronization.md](../../docs/synchronization.md).

## Transactions & post-commit sync

Составные локальные операции выполняются атомарно через `TransactionRunner`
(`RoomTransactionRunner` + `rollbackOnError()`). Сетевые пуши, инициированные внутри
транзакции, откладываются до успешного commit и отбрасываются при rollback —
см. [docs/post-commit-sync.md](../../docs/post-commit-sync.md). В suspend-методах
репозиториев для запуска фонового синка после записи используйте
`AppCoroutineContext.launchSync`, а не `launch`.

## Ключи базы и доступ к данным

Пакет `vault/` связывает ключи (`:core:security`) с базой (`:core:database`):

- `LocalDataVault` — первый запуск (новый DEK, уровень L1), открытие базы, запирание уровня PIN,
  крипто-стирание; `PinUnlocker` — разблокировка по PIN с учётом попыток; `BiometricVault` —
  биометрическая копия ключа; `ProtectionLevelSwitcher` — смена уровня и PIN;
- `VaultCore` — общая очередь операций с ключами, состояние `LocalDataState`, поколение данных
  (растёт при каждом стирании) и протокол смены набора ключей (проверить → записать атомарно →
  удалить старые ключи Keystore);
- `CryptoShredCleanupManager` — выход из аккаунта стирает ключ и файл базы, а не строки;
- репозитории `LocalDataAccessRepositoryImpl` (стирание с выходом из аккаунта, восстановление) и
  `DataProtectionRepositoryImpl` (досылка outbox перед уровнем PIN).

Источники данных и `RoomTransactionRunner` берут базу через `DatabaseHolder` на каждый вызов;
холдер предоставляет `LocalDataModule`. Pull-менеджеры, `CategoryRepositoryImpl.getByType` и
`OutboxProcessor` привязаны к нынешним данным (`DataGenerationGuard`): ответ, пришедший после
выхода с очисткой, в новую базу не пишется.
Дизайн — [docs/encryption.md](../../docs/encryption.md).

## Черновики форм

`FormDraftRepositoryImpl` хранит ввод через `DatabaseHolder` в SQLCipher.
Маппер сохраняет валюту денежного ввода отдельно от выбранной валюты счёта.
`TransactionRunner` фиксирует изменение записи и замену её черновика меткой завершения одной
транзакцией. Подробнее в [описании черновиков](../../docs/form-drafts.md).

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

## Офлайн-демо

В офлайн-демо чтение остаётся локальным, операции не попадают в Outbox. Публичный пакет принимает только USD при записи счёта или операции.
