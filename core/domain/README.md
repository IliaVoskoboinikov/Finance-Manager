# `:core:domain`

## Responsibility

Бизнес-логика и модели предметной области приложения.

Доступ к локальным данным описан без Android и без ключей: `LocalDataState` (открыты, заперты
PIN-кодом, ключ утерян), поколение данных (`ObserveLocalDataGenerationUseCase`: растёт при каждом
стирании), `DataProtectionLevel`, результаты разблокировки и смены защиты,
репозитории `LocalDataAccessRepository` и `DataProtectionRepository`. Реализации — в
`:core:data`, дизайн — [docs/encryption.md](../../docs/encryption.md).

При сбое записи восстановленной паузы PIN `PinLockout.storageError` сообщает об ошибке при
показе замка, а `PinUnlockResult.StorageError` — при вводе PIN до проверки ключа.

`utli/UiDateFormatter` переводит `Instant` в строки для экрана в зоне и локали устройства.
Отдельно он умеет менять у момента дату или время суток (`withDate`, `withTime`). Обратного
разбора строк в нём нет намеренно: строки обрезаны до минут.

`FormDraft` и `FormDraftRepository` описывают локальный ввод и атомарное завершение
форм счёта и операции. Жизненный цикл описан в [документации](../../docs/form-drafts.md).
Поле `moneyCurrencyId` хранит валюту введённого числа независимо от валюты счёта.

В `GetTransactionsByPeriodUseCase` итог получает валюту отобранных операций, если она одна
и известна. Для пустого списка, неизвестной валюты или нескольких валют используется выбранная
валюта. Пересчёт по курсу пока отсутствует ([FM-67](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/67)).

DemoMode определяет режим по точному имени пакета. DemoConfig передаёт его через Hilt.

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
    :core:domain

    classDef android-library fill:#9BF6FF,stroke:#000,stroke-width:2px,color:#000;
```
