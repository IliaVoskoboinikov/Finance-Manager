# `:core:database`

## Responsibility

Слой работы с базой данных приложения.

## Таблицы

| Таблица | Назначение |
|---|---|
| `transactions`, `account`, `category`, `currency` | доменные данные, Room — единственный источник истины |
| `outbox` | очередь исходящих операций: что нужно отправить на сервер, со статусом, счётчиком попыток и снимком запроса |
| `form_drafts` | черновики счетов и операций в той же зашифрованной базе |

`TransactionDao.hasTransactions` проверяет наличие операций по `accountLocalId` через
`SELECT EXISTS` без сортировки и загрузки списка. Запрос учитывает и записи со статусом
`PENDING_DELETE`, поскольку на сервере они ещё могут существовать.

Очередь `outbox` наполняется **в той же Room-транзакции**, что и доменное изменение, поэтому
запись данных и намерение их отправить фиксируются атомарно. Дизайн и жизненный цикл записи —
[docs/outbox.md](../../docs/outbox.md), гарантии доставки — [docs/idempotency.md](../../docs/idempotency.md).

## Шифрование и доступ к базе

Файл базы всегда зашифрован SQLCipher (`SqlCipherDatabaseFactory`, готовый ключ `x'…'` —
`RawKey`). Базу можно закрыть (уровень PIN, автоблокировка, стирание), поэтому DAO не
инжектятся: доступ — через `DatabaseHolder` (`RoomDatabaseHolder`):

- `withDatabase { }` — разовая операция с арендой: база не закроется посреди неё;
- `observe { }` — поток, который молчит, пока база закрыта, и переподписывается после открытия;
- `bindToCurrentData { }` (`DataGenerationGuard`) — привязка работы к нынешним данным: после
  `wipe()` обращения к базе изнутри неё получают `StaleDataException`. Ей пользуется синк, который
  ходит в сеть без аренды и пишет ответ позже.

Модуль ключей не знает — холдер получает готовые байты; ключами управляет `:core:data`. Провайдер
холдера тоже в `:core:data` (ему нужен `@IoDispatcher`). Дизайн —
[docs/encryption.md](../../docs/encryption.md).

## Схема и засев

- Справочник категорий (`seed/DefaultCategories`, id — серверные GUID) засевается кодом:
  `SeedDatabaseCallback` кладёт его при создании базы, поэтому
  категории есть с первого запуска, в том числе у гостя без сети.
- Рабочий сборщик и тестовые базы, которые его имитируют (`TestDatabaseFactory`), используют
  `withAppDefaults()` для засева. [Схемы 9–12](schemas) связаны миграциями 9→10, 10→11 и 11→12.
  При отсутствии миграции файл сохраняется. См. [обновление](../../docs/bd.md).
- `DatabaseFiles` распознаёт незашифрованный файл от сборок до шифрования.

> Любое изменение схемы — включая новую таблицу — требует поднятия версии
> (`@Database(version = …)`).

Проверка периода вычисляет последний день по часовому поясу устройства и исключает следующий день.

Инструментальные тесты (`src/androidTest`) — на настоящем SQLCipher:
`./gradlew :core:database:connectedDebugAndroidTest`.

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

## Пример данных

Пакеты `soft.divan.financemanager.demo` и `soft.divan.financemanager.demo.public` регистрируют Room callback
`DemoSeed`. При создании файла он добавляет один долларовый счёт и 90 операций за 178 дней.
Используются 24 штатные категории. Баланс вычисляется по операциям. Очередь Outbox остаётся пустой.
Проверка изоляции — `./gradlew :core:database:testDebugUnitTest --tests "*DemoSeedTest"`.

## Офлайн-демо

Публичный пакет .demo.public получает собственную базу с теми же примерами USD, что и локальное демо.
