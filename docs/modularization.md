# Modularization

**English** · [Русский](modularization.ru.md)

How Finance Manager organizes modules, manages dependencies and applies modular design.

## Goals

- Speed up builds and incremental compilation.
- Define clear responsibilities.
- Reuse shared core modules and feature APIs.
- Build and test modules independently.

## Module types and dependencies

The diagram simplifies module relationships.

```mermaid

graph TB
    subgraph Core
        direction TB
        common[common]:::library
        database[database]:::library
        data[data]:::library
        domain[domain]:::library
        network[network]:::library
        uikit[uikit]:::library
        logging_error[logging-error]:::library
        feature_api[core:feature-api]:::library
    end

    subgraph Features
        direction TB
        feature_api[feature:<name>:api]:::feature
        feature_impl[feature:<name>:impl]:::feature
    end

    app[app]:::app

%% App depends on Core
    app --> common
    app --> database
    app --> data
    app --> domain
    app --> network
    app --> uikit
    app --> logging_error

%% App depends on Features
    app --> feature_api
    app --> feature_impl

%% Feature pattern
    feature_api --> core_feature_api
    feature_impl --> feature_api
    feature_impl --> data
    feature_impl --> domain
    feature_impl --> network
    feature_impl --> uikit

%% Core dependencies
    data --> common
    data --> database
    data --> network
    data --> domain
    data --> logging_error


    classDef app fill:#CAFFBF,stroke:#000,stroke-width:2px,color:#000;
    classDef feature fill:#FFD6A5,stroke:#000,stroke-width:2px,color:#000;
    classDef library fill:#9BF6FF,stroke:#000,stroke-width:2px,color:#000;


```

The complete diagram of the modules and their links is shown below.

```mermaid
graph LR

    core_common["core:common"]
    core_database["core:database"]
    core_network["core:network"]
    core_domain["core:domain"]
    core_data["core:data"]
    core_uikit["core:uikit"]
    core_feature_api["core:feature-api"]
    core_logging_error["core:logging-error"]


    f_category_api["feature:category:api"]
    f_category_impl["feature:category:impl"]
    f_settings_api["feature:settings:api"]
    f_settings_impl["feature:settings:impl"]
    f_myacc_api["feature:my-accounts:api"]
    f_myacc_impl["feature:my-accounts:impl"]
    f_tt_api["feature:transactions-today:api"]
    f_tt_impl["feature:transactions-today:impl"]
    f_splash_api["feature:splash-screen:api"]
    f_splash_impl["feature:splash-screen:impl"]
    f_transaction_api["feature:transaction:api"]
    f_transaction_impl["feature:transaction:impl"]
    f_security_api["feature:security:api"]
    f_security_impl["feature:security:impl"]
    f_design_api["feature:design-app:api"]
    f_design_impl["feature:design-app:impl"]
    f_analysis_api["feature:analysis:api"]
    f_analysis_impl["feature:analysis:impl"]
    f_history_api["feature:history:api"]
    f_history_impl["feature:history:impl"]
    f_account_api["feature:account:api"]
    f_account_impl["feature:account:impl"]
    f_haptics_api["feature:haptics:api"]
    f_haptics_impl["feature:haptics:impl"]
    f_sounds_api["feature:sounds:api"]
    f_sounds_impl["feature:sounds:impl"]
    f_lang_api["feature:languages:api"]
    f_lang_impl["feature:languages:impl"]
    f_sync_api["feature:synchronization:api"]
    f_sync_impl["feature:synchronization:impl"]


    app["app"]
    sync["sync"]

    app --> core_common   
    app --> core_database 
    app --> core_network  
    app --> core_domain   
    app --> core_data    
    app --> core_uikit   
    app --> core_log_api  
    app --> core_log_impl 

    app --> f_category_api      
    app --> f_category_impl     
    app --> f_settings_api     
    app --> f_settings_impl      
    app --> f_myacc_api         
    app --> f_myacc_impl       
    app --> f_tt_api           
    app --> f_tt_impl         
    app --> f_splash_api       
    app --> f_splash_impl        
    app --> f_transaction_api  
    app --> f_transaction_impl   
    app --> f_security_api       
    app --> f_security_impl     
    app --> f_design_api     
    app --> f_design_impl       
    app --> f_analysis_api     
    app --> f_analysis_impl     
    app --> f_history_api       
    app --> f_history_impl      
    app --> f_account_api        
    app --> f_account_impl       
    app --> f_haptics_api        
    app --> f_haptics_impl      
    app --> f_sounds_api         
    app --> f_sounds_impl        
    app --> f_lang_api           
    app --> f_lang_impl         
    app --> f_sync_api           
    app --> f_sync_impl          

%% CORE INTERNAL
    core_data --> core_common    
    core_data --> core_database  
    core_data --> core_domain    
    core_data --> core_network  
    core_data --> core_log_api   
    core_log_impl --> core_log_api 

%% SYNC
    sync --> core_common 
    sync --> core_data   

%% FEATURE BASE
    f_category_api --> core_feature_api    
    f_settings_api --> core_feature_api    
    f_myacc_api --> core_feature_api       
    f_tt_api --> core_feature_api        
    f_splash_api --> core_feature_api      
    f_transaction_api --> core_feature_api 
    f_security_api --> core_feature_api    
    f_design_api --> core_feature_api      
    f_analysis_api --> core_feature_api    
    f_history_api --> core_feature_api    
    f_account_api --> core_feature_api     
    f_haptics_api --> core_feature_api     
    f_sounds_api --> core_feature_api     
    f_lang_api --> core_feature_api       
    f_sync_api --> core_feature_api        

%% FEATURE IMPLEMENTATIONS
    f_category_impl --> f_category_api
    f_category_impl --> core_network
    f_category_impl --> core_uikit
    f_category_impl --> core_data
    f_category_impl --> core_domain

    f_settings_impl --> f_settings_api
    f_settings_impl --> core_uikit
    f_settings_impl --> f_security_api
    f_settings_impl --> f_design_api
    f_settings_impl --> f_haptics_api
    f_settings_impl --> f_sounds_api
    f_settings_impl --> f_lang_api
    f_settings_impl --> f_sync_api

    f_myacc_impl --> f_myacc_api
    f_myacc_impl --> core_network
    f_myacc_impl --> core_uikit
    f_myacc_impl --> core_domain
    f_myacc_impl --> core_data
    f_myacc_impl --> f_account_api
    f_myacc_impl --> f_haptics_api

    f_tt_impl --> f_tt_api
    f_tt_impl --> core_network
    f_tt_impl --> core_uikit
    f_tt_impl --> core_domain
    f_tt_impl --> f_transaction_api
    f_tt_impl --> f_history_api
    f_tt_impl --> f_haptics_api

    f_splash_impl --> f_splash_api
    f_splash_impl --> core_uikit

    f_transaction_impl --> f_transaction_api
    f_transaction_impl --> core_domain
    f_transaction_impl --> core_data
    f_transaction_impl --> core_uikit
    f_transaction_impl --> f_haptics_api
    f_transaction_impl --> f_sounds_api

    f_security_impl --> f_security_api
    f_security_impl --> core_network
    f_security_impl --> core_uikit
    f_security_impl --> core_domain

    f_design_impl --> f_design_api
    f_design_impl --> core_uikit
    f_design_impl --> f_haptics_api

    f_analysis_impl --> f_analysis_api
    f_analysis_impl --> core_uikit
    f_analysis_impl --> core_domain

    f_history_impl --> f_history_api
    f_history_impl --> core_domain
    f_history_impl --> core_data
    f_history_impl --> core_uikit
    f_history_impl --> f_transaction_api
    f_history_impl --> f_analysis_api

    f_account_impl --> f_account_api
    f_account_impl --> core_domain
    f_account_impl --> core_uikit
    f_account_impl --> f_haptics_api

    f_haptics_impl --> f_haptics_api
    f_haptics_impl --> core_uikit
    f_haptics_impl --> core_common

    f_sounds_impl --> f_sounds_api
    f_sounds_impl --> core_common
    f_sounds_impl --> core_uikit

    f_lang_impl --> f_lang_api
    f_lang_impl --> core_uikit

    f_sync_impl --> f_sync_api
    f_sync_impl --> core_uikit
    f_sync_impl --> core_domain
    f_sync_impl --> sync

```

## Module documentation

Every module has an English `README.md` and a Russian `README.ru.md`. They explain purpose, responsibilities and dependencies, helping developers navigate the project and maintain architectural discipline.

### Module README

Include the purpose, module type (`app`, `core`, `feature:api`, `feature:impl` or `utils`), dependencies, public contracts and important constraints.

### Module index

See the [module list](modules.md).

### Module types

#### Application module

`:app` provides `App` and `MainActivity`, configures Hilt and navigation (`RootNavGraph`, `BottomNavGraph` and `FMNavigationBar`), and depends on all `feature:*:api` and `core:*` modules.

#### Core modules (`core:*`)

- `core:common` — shared utilities, extensions and base classes.
- `core:domain` — models (`Account`, `Transaction`, `Category`, `Period`), interfaces (`AccountRepository`, `TransactionRepository`) and use cases (`GetAccountsUseCase`, `GetTransactionsByPeriodUseCase`).
- `core:data` — repositories, Room, Retrofit, DataStore and local and remote sources.
- `core:database` — Room configuration, `FinanceManagerDatabase`, DAO and migrations.
- `core:network` — Retrofit, OkHttp, API interfaces, interceptors and connectivity monitoring.
- `core:feature-api` — navigation and feature contracts.
- `core:uikit` — common visual components, themes and UI utilities.
- `core:logging-error` — logging and error handling.

Core modules may depend on each other, e.g. `core:data` → `core:database`. They cannot depend on `feature:*` or `app`.

#### Feature modules (`feature:*:api` and `feature:*:impl`)

Each feature splits into `feature:<name>:api` for navigation contracts, interfaces and shared types, and `feature:<name>:impl` for Compose screens, components, ViewModels and DI.

- `feature:my-accounts:api` and `feature:my-accounts:impl` manage accounts.
- `feature:transaction:api` and `feature:transaction:impl` create and edit transactions.
- `feature:history:*`, `feature:analysis:*` and `feature:transactions-today:*` cover history and analytics.
- `feature:settings:*`, `feature:languages:*`, `feature:design-app:*`, `feature:haptics:*` and `feature:sounds:*` manage locale, theme, sound and vibration.
- `feature:security:*` covers security settings, PIN and access protection.

Feature APIs depend only on core. Implementations may depend on their API, core and other feature APIs. Avoid dependencies on other implementations. This supports reuse and prevents cycles.

#### Utility modules

- `:sync` handles background sync, scheduling and notifications through WorkManager. It depends on `core:data`, `core:network` and `core:domain`.
- `:lint` provides custom Android Lint checks.

## Build logic

`build-logic/` contains convention plugins in `:build-logic:convention`.

- `AndroidAppConventionPlugin`
- `AndroidBaseConventionPlugin`
- `FeatureApiConventionPlugin`
- `FeatureImplConventionPlugin`
- `CoreConventionPlugin`
- `JvmLibraryConventionPlugin`
- `HiltConventionPlugin`
- `BuildTimeTrackerConventionPlugin`

These apply plugins such as `com.android.application`, `com.android.library`, `org.jetbrains.kotlin.android`, `ksp` and `hilt`, add common dependencies (`core`, `uikit`, `logging-error`), enable `ktlint` for Android and JVM modules and configure Kotlin, Java and the Android Gradle Plugin. Use the appropriate `soft.divan.*` plugin in a new module's `build.gradle.kts`.
