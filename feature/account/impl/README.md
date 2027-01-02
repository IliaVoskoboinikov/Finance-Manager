# `:feature:account:impl`

## Responsibility

Создание и редактирование счёта пользователя: экран `AccountScreen` и `AccountViewModel`
(режимы `AccountMode.Create` / `AccountMode.Edit` — имя, баланс, валюта), а также удаление
счёта с экрана редактирования.

При ошибке загрузки экран сообщает, что не удалось загрузить счёт или черновик.
При ошибке сохранения `AccountViewModel` отправляет событие `AccountEvent.ShowError`
с сообщением об ошибке сохранения счёта или черновика.

Use case-ы модуля: `CreateAccountUseCase`, `UpdateAccountUseCase`, `GetAccountByIdUseCase`,
`DeleteAccountUseCase`. Удаление — мягкое (offline-first): в data-слое счёт помечается
`syncStatus = PENDING_DELETE` и не удаляется, пока по нему есть транзакции
(проверка в `AccountRepositoryImpl.delete`).

Сохранение и удаление выполняются по одному за раз, а после успеха экран больше не принимает
действий: двойной тап по ✓ не отправит на сервер второй запрос.

`AccountUi` хранит `createdAt` и `updatedAt` как `Instant`, без перевода в строку и обратно,
поэтому секунды не теряются. `updatedAt` при сохранении берётся из внедрённого
`java.time.Clock`.

Имя, баланс и валюта восстанавливаются из [локального черновика](../../../docs/form-drafts.md)
после системного завершения процесса.
При смене валюты после ввода баланса форма требует подтвердить число в новой валюте.
Если при смене валюты синхронизация обновила баланс, форма показывает новый баланс
и ждёт повторного сохранения.

Модуль реализует `AccountFeatureApi` из `:feature:account:api` и регистрирует экран по
ключу `AccountKey` в общем `entryProvider` приложения.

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
    subgraph :feature
        subgraph :feature:account
            :feature:account:api
            :feature:account:impl
        end

        :feature:haptics:api
    end

    subgraph :core
        :core:uikit
        :core:domain
        :core:feature-api
    end

    :feature:account:impl --> :feature:account:api
    :feature:account:impl --> :core:domain
    :feature:account:impl --> :core:uikit
    :feature:account:impl --> :feature:haptics:api
    :feature:account:api --> :core:feature-api

    classDef android-library fill:#9BF6FF,stroke:#000,stroke-width:2px,color:#000;
```

## Офлайн-демо

В публичном демо счёт создаётся в USD, выбор валюты отключён.
