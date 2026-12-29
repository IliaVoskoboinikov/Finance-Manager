# `:core:domain`

**English** · [Русский](README.ru.md)

## Responsibility

Business logic and domain models.

The local data contract is independent of Android and keys. It defines `LocalDataState` (open, PIN-locked or key lost), the data generation (`ObserveLocalDataGenerationUseCase`, incremented on every wipe), `DataProtectionLevel`, unlock and protection-change results and the `LocalDataAccessRepository` and `DataProtectionRepository` interfaces. See `:core:data` for implementations and [encryption](../../docs/encryption.md) for the design.

`utli/UiDateFormatter` formats `Instant` for display using the device's time zone and locale. `withDate` and `withTime` change the date or time separately. The formatter deliberately avoids parsing display strings back because they omit seconds.

`FormDraft` and `FormDraftRepository` model local input and atomic completion of
account and transaction forms. See the [draft lifecycle](../../docs/form-drafts.md).
`moneyCurrencyId` stores the currency of the entered amount independently of the account currency.

`GetTransactionsByPeriodUseCase` uses the filtered transactions' currency for the total
when they share a single known currency. For an empty list, an unknown currency or
multiple currencies, it uses the selected currency. Exchange rate conversion is pending
([FM-67](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/67)).

`DemoMode` identifies the mode by the exact package name. `DemoConfig` provides it through Hilt.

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
