# `:feature:transaction:impl`

## Responsibility

Обработка и отображение транзакции пользователя.

Правка откатывает сумму на счёте сохранённой операции и применяет новую на выбранном счёте: при
смене счёта сумма переезжает со старого счёта на новый (сервер пересчитывает оба счёта сам).
Удаление идёт по id операции и откатывает её сохранённую версию из БД: несохранённые правки на
экране в него не попадают.

Сохранение и удаление выполняются по одному за раз, а после успеха экран больше не принимает
действий: двойной тап по ✓ не создаст операцию дважды и не изменит баланс счёта второй раз.

Дата операции, `createdAt` и `updatedAt` хранятся в `TransactionUi` как `Instant`, без
потери точности (с секундами и их долями). Экран показывает их как `dd.MM.yyyy` и `HH:mm`,
но обратно из этих строк ничего не собирает. Поэтому правка комментария не обрезает время
операции до минут и не проигрывает last-write-wins серверной версии. Пикер даты меняет только
день, а пикер времени — только часы и минуты, причём только если они изменились. Оба пикера
открываются на текущей дате и времени операции. `updatedAt` при сохранении берётся из
внедрённого `java.time.Clock`.

Если новую операцию не из чего собрать (нет счёта или категорий нужного типа), экран показывает
пустое состояние: без счёта — кнопку «Создать счёт» (переход на `AccountKey` из
`:feature:account:api`), без категорий — пояснение и «Закрыть». Пока экран открыт, он слушает БД
и сам откроет форму, когда данные появятся; после этого форма уже не пересобирается и ввод не
теряется.

При системном завершении процесса ввод восстанавливается из
[локального черновика](../../../docs/form-drafts.md).
Если синхронизация изменила счёт, валюту или категорию за время редактирования,
форма обновляется с сохранением ввода и требует повторного подтверждения.
При редактировании операции валюта явно выбранного счёта проверяется перед записью,
а восстановленные правки повторно сохраняются в черновик.
При смене валюты введённой суммы пользователь подтверждает число в новой валюте.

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
        subgraph :feature:transaction
            :feature:transaction:api
            :feature:transaction:impl
        end

        :feature:account:api
        :feature:haptics:api
        :feature:sounds:api
    end

    subgraph :core
        :core:data
        :core:domain
        :core:uikit
        :core:feature-api
    end

    :feature:transaction:impl --> :feature:transaction:api
    :feature:transaction:impl --> :core:domain
    :feature:transaction:impl --> :core:data
    :feature:transaction:impl --> :core:uikit
    :feature:transaction:impl --> :feature:account:api
    :feature:transaction:impl --> :feature:haptics:api
    :feature:transaction:impl --> :feature:sounds:api
    :feature:transaction:api --> :core:feature-api

    classDef android-library fill:#9BF6FF,stroke:#000,stroke-width:2px,color:#000;
```
