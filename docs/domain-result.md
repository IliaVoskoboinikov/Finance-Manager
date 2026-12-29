# DomainResult and error handling

**English** · [Русский](domain-result.ru.md)

How Finance Manager uses `DomainResult` for error handling in `core:domain`.

## Why use DomainResult?

The domain layer needs a consistent representation of success and failure. It keeps `Throwable` out of the UI and distinguishes missing data, network failures, permission errors and unknown errors.

Kotlin's `Result<T>` uses `Throwable` as its cause. Finance Manager defines its own `DomainError` hierarchy and result type.

```kotlin
sealed interface DomainResult<out T> {
    data class Success<T>(val data: T) : DomainResult<T>
    data class Failure(val error: DomainError) : DomainResult<Nothing>
}
```

`DomainError` defines a separate hierarchy.

```kotlin
sealed interface DomainError : AppError {

    data object NoData : DomainError
    data object Unauthorized : DomainError
    data object OperationNotAllowed : DomainError
    data object NetworkUnavailable : DomainError

    data class Unknown(
        override val cause: Throwable?
    ) : DomainError
}
```

- Success returns `DomainResult.Success<T>(data)`.
- Failure returns `DomainResult.Failure(DomainError)`.

## Helper functions

Use extensions to work with `DomainResult`.

```kotlin
inline fun <T, R> DomainResult<T>.fold(
    onSuccess: (T) -> R,
    onFailure: (DomainError) -> R
): R = when (this) {
    is DomainResult.Success -> onSuccess(data)
    is DomainResult.Failure -> onFailure(error)
}

inline fun <T> DomainResult<T>.onSuccess(
    action: (T) -> Unit
): DomainResult<T>

inline fun <T> DomainResult<T>.onFailure(
    action: (DomainError) -> Unit
): DomainResult<T>

fun <T> DomainResult<T>.getOrNull(): T?
```

Use `fold` to combine results in use cases. ViewModels use `onSuccess` and `onFailure` to update `UiState`.

## Domain interfaces

Repository and use case interfaces in `core:domain` return `DomainResult`.

```kotlin
interface GetAccountsUseCase {
    operator fun invoke(): Flow<DomainResult<List<Account>>>
}

interface AccountRepository {
    suspend fun create(account: Account): DomainResult<Unit>
    fun getAll(): Flow<DomainResult<List<Account>>>
    suspend fun update(account: Account): DomainResult<Unit>
    suspend fun delete(id: String): DomainResult<Unit>
    suspend fun getById(id: String): DomainResult<Account>
}
```

`Flow<DomainResult<T>>` lets a stream emit new data on success and signal failures without throwing exceptions or terminating the stream.

## Combining results

`GetTransactionsByPeriodUseCaseImpl` combines accounts, categories and transactions and handles failures from each source. The simplified structure is:

```kotlin
// 1. Base data: accounts, currency and categories
private fun baseDataFlow():
        Flow<DomainResult<Triple<List<Account>, CurrencySymbol, List<Category>>>> = ...

// 2. Use baseDataFlow to collect transactions for the period
override fun invoke(...): Flow<DomainResult<Triple<List<Transaction>, CurrencySymbol, List<Category>>>> =
    baseDataFlow().flatMapLatest { baseResult ->
        when (baseResult) {
            is DomainResult.Failure -> flowOf(DomainResult.Failure(baseResult.error))
            is DomainResult.Success -> fetchAndCombineTransactions(...)
        }
    }
```

Return the first failure if any result failed. Otherwise assemble the successful data.

```kotlin
val results: Array<DomainResult<List<Transaction>>> = ...
val failure = results.firstOrNull { it is DomainResult.Failure }
if (failure != null) {
    return DomainResult.Failure(failure.error)
}

val allTransactions = results
    .filterIsInstance<DomainResult.Success<List<Transaction>>>()
    .flatMap { it.data }

return DomainResult.Success(Triple(allTransactions, currency, categories))
```

## Using results in the UI

A ViewModel typically collects and maps the results.

```kotlin
viewModelScope.launch {
    getAccountsUseCase()
        .collect { result ->
            result.fold(
                onSuccess = { accounts ->
                    _uiState.value = UiState.Success(accounts)
                },
                onFailure = { error ->
                    _uiState.value = UiState.Error(mapErrorToUiMessage(error))
                }
            )
        }
}
```

`UiState.Success` holds display-ready data. `UiState.Error` stores an enum, an error code or a message resource (`@StringRes`). The UI handles Loading, Success, Error and Empty states and sees the messages and actions associated with failures.

## Why avoid exceptions?

Exceptions signal errors but are harder to combine across sources and easy to miss in complex Flow pipelines. `DomainResult` makes both outcomes explicit, supports composition and mapping, and works naturally with coroutines and `Flow`.
