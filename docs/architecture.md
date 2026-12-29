# Architecture

**English** · [Русский](architecture.ru.md)

How Finance Manager organizes its layers and modules and moves data from the local database and network to the UI.

## Goals and requirements

- Follow the [Guide to app architecture](https://developer.android.com/jetpack/guide).
- Use Clean Architecture and MVVM.
- Support modular development and collaboration.
- Simplify unit and integration testing.
- Keep builds fast as the project grows.

## Overview

- **Presentation** — Jetpack Compose screens, ViewModels and navigation.
- **Domain** (`core:domain`) — use cases and domain models.
- **Data** (`core:data`, `core:database`, `core:network`) — repositories, Room, DataStore and networking.

Kotlin Flow implements unidirectional data flow. UI events travel down through ViewModel → UseCase → Repository. Data travels up through Repository → UseCase → ViewModel → UI.

### Data flow

```mermaid
flowchart TB
    subgraph UI["UI layer (Compose)"]
        Screen["Compose Screen <br/> (feature:*:impl)"]
    end

    subgraph VM["Presentation <br/> (ViewModel)"]
        ViewModel["ViewModel<br/> (app / feature:*:impl)"]
    end

    subgraph DOMAIN["Domain layer <br/> (core:domain)"]
        UseCase["UseCase <br/> (GetAccounts, GetTransactions...)"]
    end

    subgraph DATA["Data layer"]
        Repo["Repository <br/> (core:data)"]
        DB["Room DB <br/> (core:database)"]
        DS["DataStore <br/> (core:data / feature)"]
        NET["Retrofit API<br/> (core:network)"]
    end

    Screen -->|" user events "| ViewModel
    ViewModel -->|" calls "| UseCase
    UseCase -->|" suspend / Flow "| Repo
    Repo -->|" read / write "| DB
    Repo --> DS
    Repo --> NET
    DB --> Repo
    DS --> Repo
    NET --> Repo
    Repo -->|" Flow<DomainModel> "| UseCase
    UseCase --> ViewModel
    ViewModel -->|" UiState "| Screen
```

### Example: My accounts

1. The user opens My Accounts.
2. Navigation in `app` creates the Compose screen and `MyAccountsViewModel`.
3. The ViewModel invokes `GetAccountsUseCase`.
4. The use case calls `AccountRepository` in `core:data`.
5. The repository reads `FinanceManagerDatabase` (Room) and initiates a network refresh.
6. It returns `Flow<DomainResult<List<Account>>>`.
7. The ViewModel maps domain data to `MyAccountsUiModel` and builds `MyAccountsUiState`.
8. The screen collects `uiState` with `collectAsStateWithLifecycle()` and displays the account list.

## Data layer

The offline-first model uses Room as the source of truth and the network for synchronization.

- `core:data` implements `AccountRepository`, `CategoryRepository`, `TransactionRepository`, `CurrencyRepository` and other domain contracts. It provides local and remote data sources and maps entities, DTOs and domain models.
- `core:database` provides `FinanceManagerDatabase`, DAOs for accounts, categories and transactions, converters and migrations.
- `core:network` configures `Retrofit` and `OkHttpClient`. `AuthInterceptor` supplies the API token, `NetworkConnectionInterceptor` checks connectivity, `RetryInterceptor` retries transient errors and `LoggingInterceptor` logs requests and responses. `NetworkMonitor` observes connectivity.
- `DataStore` in `core:data`, `sync` and feature modules stores settings such as theme, language, sound, vibration and sync preferences.

### Reading data

Repositories expose `Flow<T>` streams. Room and DataStore provide local data. Network failures leave the last valid data available to the UI.

### Writing and synchronizing

Repositories write through suspend methods and reconcile local and remote sources. Successful API responses update Room. The UI observes these updates. The `sync` module schedules background work with WorkManager, manages the interval through use cases and reports sync status to users.

## Domain layer

`core:domain` holds domain models (`Transaction`, `Account` and `Category`), repository interfaces and use cases such as `GetAccountsUseCase` and `GetCategoriesUseCase`.

The UI need not know whether data comes from a network, database or cache. Screens share business logic through use cases. Tests can mock repositories and check individual use case behavior.

## Presentation layer

Jetpack Compose UI spans three groups.

- `app` contains `MainActivity`, `App` (`Application` with `@HiltAndroidApp`), root navigation, bottom bar, feature graphs and shared state in `MainViewModel` and `UiState`.
- `feature:*:impl` contains screens such as `MyAccountsScreen`, `HistoryScreen` and `SettingsScreen`, feature ViewModels, DI bindings for repositories and use cases, and local UI states.
- `core:uikit` contains shared buttons, lists, TopBar, icons, themes and colors based on Material 3.

### UI state modeling

Immutable data classes describe concrete states such as `MyAccountsUiState.Success`. Sealed classes enumerate `Loading`, `Error`, `EmptyData` and `Success`.

Repositories expose `Flow<DomainModel>`. Use cases combine or transform streams. ViewModels map domain models to UI state. Compose reads state and renders the screen.

### User actions

Compose components receive lambdas such as `onClick`, `onNavigateToX` and `onRetry`. They call ViewModel methods, which invoke use cases or repositories, update `UiState` via `MutableStateFlow` and trigger navigation or effects as needed. This makes data flow explicit and behavior predictable, simplifying tests and debugging.

## Navigation

Navigation 3 follows the `api` and `impl` split.

- `core:feature-api` and `feature:*:api` define contracts and `NavKey` instances with screen arguments as fields.
- `feature:*:impl` implements screens and registers its `NavEntry` instances in the common `entryProvider`.
- `app` assembles the graph from `Set<FeatureApi>` and owns the root stack and a separate stack for each bottom navigation tab.

Each feature separates its keys and arguments in `api` from screen implementations in `impl`. This reduces coupling and simplifies refactoring.
