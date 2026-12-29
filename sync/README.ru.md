# `:sync`

[English](README.md) · **Русский**

## Назначение

Служба синхронизации данных приложения.

- `SyncWorker` запускается только на открытых локальных данных: база уровня PIN заперта или ключ
  утерян — `Result.success()` без работы (`retry()` дал бы шторм повторов на закрытой базе).
  Воркер в свежем процессе ждёт конца инициализации ключей.
- `SyncInitializer` планирует периодический синк и запускает разовый **при каждом** переходе
  данных в `Open`: на уровне PIN это каждая разблокировка. См.
  [docs/encryption.md](../docs/encryption.ru.md).
- `WorkManagerSyncScheduler` задаёт обоим запросам backoff `EXPONENTIAL` от
  `OutboxRetryPolicy.BASE_DELAY_MILLIS`: синк просит повтор и тогда, когда запись очереди ждёт
  своего backoff, и повтор не должен приходить раньше её срока. См.
  [docs/outbox.md](../docs/outbox.ru.md#отложенные-записи).

Строки foreground-уведомления синка (имя и описание канала, заголовок) лежат в ресурсах модуля
(`res/values`, `res/values-ru`).

## Граф зависимостей модуля

<!--region graph-->

```mermaid
---
config:
  layout: elk
  elk:
    nodePlacementStrategy: SIMPLE
---
graph TB
    :sync --> :core:data
    :sync --> :core:common
    :sync --> :core:workmanager
    :sync --> :core:domain

    classDef android-library fill:#9BF6FF,stroke:#000,stroke-width:2px,color:#000;
```
