# Локальная база данных

[English](bd.md) · **Русский**

Локальная база данных используется для хранения финансовых данных пользователя
в offline-first режиме и служит источником данных для слоя `core:data`.

База данных хранит:

- счета пользователя
- категории доходов и расходов
- транзакции
- состояние синхронизации с сервером
- локальные [черновики форм](./form-drafts.ru.md)

Модель данных спроектирована с учетом:

- офлайн-работы
- последующей синхронизации
- разделения `localId` и `serverId`

---

## Сущности и связи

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

## Решения и почему

**Связи логические, а не enforced-FK.** В Room-сущностях намеренно **не**
используются `@ForeignKey` и `@Index`:

- **offline-first:** транзакция ссылается на счёт по `accountLocalId`, при этом
  счёт может быть создан офлайн и ещё не иметь `serverId` — жёсткий FK мешал бы
  промежуточным состояниям;
- **мягкие удаления:** записи не удаляются сразу, а помечаются
  `syncStatus = PENDING_DELETE` до подтверждения сервером;
- **порядок синка** (категории → счета → транзакции) и разрешение конфликтов
  (last-write-wins) реализованы в коде, а не констрейнтами БД.

Целостность данных обеспечивают репозитории и sync-менеджеры. Индексы
(например, `transactions(accountLocalId, transactionDate)` и `transactions(serverId)`)
имеет смысл добавить как оптимизацию при росте объёма транзакций — с
обязательным увеличением версии схемы.

## Ограничения

- **Поддерживаемые версии.** Room 2.8.4, схемы [9–12](../core/database/schemas).
  Схема 9 получена через KSP из коммита `faeb2cc1` с включённым экспортом.
  В версии 10 хранится ссылка `accountLocalId`, копия `accountServerId` удалена.
  Автомиграция 9 → 10 сохраняет счёт, операции и очередь. Для версий до 9
  и откатов нет пути миграции. При ошибке открытия Room сохраняет файл.
- **Переход с 10 на 11** добавляет таблицу черновиков и сохраняет существующие данные.
- **Переход с 11 на 12** добавляет поле `moneyCurrencyId` в `form_drafts`. У старых строк
  валюта ввода неизвестна, поэтому поле остаётся пустым.
- **Preview v.0.2.0 использует открытый SQLite версии 4.** Автоматического импорта
  в SQLCipher нет. До обновления вручную перепиши счета, остатки и историю в безопасное
  место и сверь суммы. Если записи нужны, отложи обновление. Без набора ключей
  появится экран восстановления. Повторный запуск не конвертирует файл.
  Сброс удаляет записи без возможности восстановления.
- **Справочник категорий засевается кодом.** `SeedDatabaseCallback` кладёт 24 категории из
  `DefaultCategories` при создании базы. Id совпадают с GUID
  серверного засева, поэтому синк обновляет те же строки, а операции гостя после входа
  ссылаются на категории, которые есть на сервере. Раньше справочник шёл ассетом
  `category_db.db`, но ассет был старше схемы, и деструктивная миграция выбрасывала его: на
  свежей установке категорий не было вовсе ([FM-128](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/128)).

## Связанные задачи

| Задача | О чём |
| :--- | :--- |
| [FM-107](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/107) | настоящие миграции Room и `MigrationTestHelper` вместо деструктивной миграции |
| [FM-199](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/199) | заморозка схемы v1: все изменения схемы до релиза |
| [FM-106](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/106) | индексы для `transactions` |

## Ключевые файлы

| Файл | Роль |
| :--- | :--- |
| `core/database/.../db/FinanceManagerDatabase.kt` | `@Database`: сущности, версия схемы |
| `core/database/.../entity/*Entity.kt` | Room-сущности: счёт, категория, транзакция, валюта |
| `core/database/.../holder/SqlCipherDatabaseFactory.kt` | открытие зашифрованной базы (SQLCipher) |
| `core/database/.../db/DatabaseDefaults.kt` | общая настройка сборщика: засев при создании |
| `core/database/.../seed/DefaultCategories.kt` | справочник категорий с серверными GUID |
| `core/database/.../seed/SeedDatabaseCallback.kt` | засев при создании |
