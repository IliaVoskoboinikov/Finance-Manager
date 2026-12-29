# `:feature:transaction:impl`

**English** · [Русский](README.ru.md)

## Responsibility

Displays and manages a user's transaction.

Editing reverses the saved amount on the original account and applies the new amount to the selected account. When the account changes, the server recalculates both balances. Deletion uses the transaction ID and reverses the version stored in the database, ignoring unsaved edits.

Only one save or delete runs at a time. After success the screen stops accepting actions, so tapping ✓ twice cannot create a duplicate or change the balance again.

`TransactionUi` stores the transaction date, `createdAt` and `updatedAt` as `Instant` with full precision. The screen displays `dd.MM.yyyy` and `HH:mm` without parsing those strings back. Editing a comment therefore preserves seconds and fractions and avoids losing to the server's version under last-write-wins. The date picker changes only the day. The time picker changes hours and minutes only when they differ. Both open at the current transaction date and time. On save, `updatedAt` comes from the injected `java.time.Clock`.

When a new transaction lacks an account or a matching category, the screen shows an empty state. Without an account, **Create account** opens `AccountKey` from `:feature:account:api`. Without categories, the screen explains the issue and offers **Close**. The screen observes the database and opens the form as soon as the data is available. It then preserves the user's input without rebuilding the form.

After the system kills the process, the form restores input from a
[local draft](../../../docs/form-drafts.md).
If sync changed the account, currency or category during editing, the form refreshes,
keeps the input and asks for confirmation again.
When editing a transaction, the form checks the explicitly selected account's currency
before writing and saves restored edits back to the draft.
Changing the currency of an entered amount requires confirmation of the number in
the new currency. Selecting an account also records the amount's currency. If sync
changed the amount, the user sees the new value and confirms it before moving the transaction.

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
