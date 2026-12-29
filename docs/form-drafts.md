# Form drafts

**English** · [Русский](form-drafts.ru.md)

Account and transaction forms load when the screen opens. Each new subscription to
`uiState` receives the current ViewModel state. After the system kills the process,
Navigation 3 restores the back stack entry. Its `SavedStateHandle` contains a random
ID that the ViewModel uses to retrieve the input from SQLCipher.

The form stores monetary input as a string to preserve entries such as `25.`.
Selecting an account records the amount's currency even if the number stays the same.
When moving a transaction or changing an account's currency, the form checks the
amount against the displayed value. If sync changed it, the form shows the updated
value and waits for the user to save again.

The form stores the amount or balance currency separately from the account currency.
If they differ, it shows both currencies and blocks saving until the user confirms
the number in the new currency. There is no exchange rate conversion. Version 11 drafts
lack the original input currency, so the user must confirm it. If only the selected
account's currency survived, the user must select the account again. Selecting the
same account again saves its ID.

The form stores timestamps with `Instant` precision and tracks edited date and time
components separately. Display formatting has no effect on saved values.

A transaction draft includes the selected account and category IDs. On restoration,
the form reloads the available accounts and categories. If either selection has
disappeared, the input remains available and the user must make a new selection.

When editing, the ViewModel reloads the saved record and applies only the fields
the user changed. For example, renaming an account in a draft preserves a balance
updated by sync. On confirmation, the form rereads the record in the same transaction.
If the merged account, currency or category differs from the displayed selection,
saving stops. The form reloads the record and selection lists, retains the input
and waits for confirmation again.
For an explicitly selected account, the form reads its current currency on restoration
and checks it in the transaction before saving. Reloading the form writes restored
edits back to the draft, including after a write failure.
The draft retains explicit edits even when sync has already brought the record
to the same value by the time the form opens.

If a PIN locks the database, writes and cleanup wait for unlock. On a write error,
the screen reports the failure and continues to display the current input.

## When drafts are removed

- Confirming the form or deleting the record replaces the input with a completion
  marker in the same Room transaction. After a rollback, the user can retry with the
  same input. When an old stack is restored, the marker closes the completed form.
  Confirming again skips the business operation. The marker contains only the draft
  ID and technical fields and stays until local data is wiped. The close event
  remains available after screen recreation while the ViewModel is alive.
- Navigating back clears the form's ViewModel in Navigation 3. The repository
  launches deletion in a background coroutine when the database is available.
  If the process ends before cleanup finishes or SQL fails, the draft may remain
  in SQLCipher until local data is wiped.
- Removing the task from recents after the OS has killed the process can leave
  a row without a navigation entry. It stays in SQLCipher until local data is wiped.
- Wiping local data deletes the database file and its drafts. The repository
  checks the data generation and binds to the `DatabaseHolder` generation at creation.

Drafts stay in the local `form_drafts` table. Only confirmed account or transaction
operations enter the sync queue.

## Key files

| File | Role |
|---|---|
| `AccountViewModel.kt`, `TransactionViewModel.kt` | Input, restoration and form lifecycle |
| `FormDraftRepositoryImpl.kt` | Database access and atomic form completion |
| `FormDraftMigration.kt` | Upgrade from version 10 to 12 with existing records preserved |
