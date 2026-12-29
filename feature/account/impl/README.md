# `:feature:account:impl`

**English** · [Русский](README.ru.md)

## Responsibility

`AccountScreen` and `AccountViewModel` create and edit accounts using `AccountMode.Create` and `AccountMode.Edit`. Users can change the name, balance and currency or delete an account from the edit screen.

Use cases include `CreateAccountUseCase`, `UpdateAccountUseCase`, `GetAccountByIdUseCase` and `DeleteAccountUseCase`. Offline-first deletion sets `syncStatus = PENDING_DELETE` in the data layer. `AccountRepositoryImpl.delete` prevents deletion while transactions still reference the account.

Only one save or delete runs at a time. After success the screen stops accepting actions, so a double tap on ✓ cannot send a second request.

`AccountUi` retains `createdAt` and `updatedAt` as `Instant`. Avoiding a string round trip preserves seconds. On save, `updatedAt` comes from the injected `java.time.Clock`.

The module implements `AccountFeatureApi` from `:feature:account:api` and registers `AccountKey` in the app's `entryProvider`.

After the system kills the process, the form restores the name, balance and currency
from a [local draft](../../../docs/form-drafts.md).
Changing the currency after entering a balance requires confirmation of the number
in the new currency. If sync updated the balance during the currency change, the form
shows the new balance and waits for the user to save again.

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

## Offline demo

The public demo creates accounts in USD and disables currency selection.
