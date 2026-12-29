# `:app`

[English](README.MD) · **Русский**

## Назначение

Корневой модуль приложения — собирает все модули вместе:

- `App` (`@HiltAndroidApp`) и `MainActivity` (`@AndroidEntryPoint`) — точки входа.
- `presenter/navigation/RootNavGraph.kt` и `BottomNavGraph.kt` — корневой навигационный
  граф: внедряет `FeatureApi` всех фич через Hilt и вызывает их `registerGraph(...)`,
  так что фичи не ссылаются на экраны друг друга напрямую.
- `di/` — app-уровневая DI-конфигурация (`AppModule`, сборка графа фич).
  Необработанные ошибки корутин в `ApplicationScope` попадают в `ErrorLogger`.
  В release с настроенным Firebase такие ошибки по умолчанию отправляются в Crashlytics
  как нефатальные события. Отчёт содержит фиксированное описание, типы и стеки цепочки
  причин без исходных сообщений и подавленных исключений. Без Firebase остаётся только logcat.
- Тема на старте: окно `Theme.FinanceManager` (DayNight, фон из `values`/`values-night`
  `colors.xml`), `MainActivity` не рисует контент, пока не прочитан режим темы, передаёт его
  системе через `UiModeManager.setApplicationNightMode` (API 31+, системный сплэш в нужной
  теме) и задаёт стиль system bars по теме приложения (`presenter/theme/ThemeModeExt.kt`).
- Доступ к локальным данным: `App` читает ключи базы до всего остального
  (`InitializeLocalDataUseCase`), `MainActivity` строит главный экран только при открытых данных
  (замок уровня PIN, экран потери ключа), ставит `FLAG_SECURE` до первого кадра. Замок заменяет
  граф, но `presenter/LocalDataHost` хранит его состояние (`rememberSaveableStateHolder`) и
  ViewModel (`MainGraphViewModel`) до разблокировки; стирание данных, пока граф скрыт (поколение
  данных `ObserveLocalDataGenerationUseCase` сменилось), сбрасывает сессию графа целиком;
  `lifecycle/LocalDataAutoLock` закрывает базу уровня PIN через 5 минут в фоне. См.
  [docs/encryption.md](../docs/encryption.ru.md).
- Бэкапы: `res/xml/data_extraction_rules.xml` и `backup_rules.xml` исключают все данные из
  облачного бэкапа и переноса между устройствами.
- Конфигурация сборки: подпись, manifest-плейсхолдеры Yandex OAuth
  (`YANDEX_CLIENT_ID` из `local.properties` / CI-секрета, см. `:feature:auth:impl`).
- `proguard-rules.pro` — keep-правила R8 для release: Gson DTO, ключи Navigation 3 и
  `-dontwarn` для классов, которых нет в зависимостях (`kotlinx.parcelize` у Yandex ID SDK).

`:app` зависит от всех `:core:*`, всех `:feature:*:api`/`:feature:*:impl` и `:sync`.
Граф модулей проверяется задачей `./gradlew :app:assertModuleGraph`.

## Граф зависимостей модуля

Упрощённая диаграмма.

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
        auth[auth]:::library
        logging_error[logging-error]:::library
        core_feature_api[core:feature-api]:::library
    end

    subgraph Features
        direction TB
        feature_api[feature:<name>:api]:::feature
        feature_impl[feature:<name>:impl]:::feature
    end

    app[app]:::app
    sync[sync]:::library

%% App зависит на Core
    app --> common
    app --> database
    app --> data
    app --> domain
    app --> network
    app --> uikit
    app --> auth
    app --> logging_error
    app --> sync

%% App зависит на Features
    app --> feature_api
    app --> feature_impl

%% Feature паттерн
    feature_api --> core_feature_api
    feature_impl --> feature_api
    feature_impl --> data
    feature_impl --> domain
    feature_impl --> network
    feature_impl --> uikit

%% Core взаимозависимости
    data --> common
    data --> database
    data --> network
    data --> domain
    data --> auth
    data --> logging_error


    classDef app fill:#CAFFBF,stroke:#000,stroke-width:2px,color:#000;
    classDef feature fill:#FFD6A5,stroke:#000,stroke-width:2px,color:#000;
    classDef library fill:#9BF6FF,stroke:#000,stroke-width:2px,color:#000;


```

## Публичное офлайн-демо

Пакет `soft.divan.financemanager.demo.public` устанавливается рядом с обычным приложением и
локальной бетой. У него отдельное хранилище, только USD и нет синхронизации. Политика доступна
в «Настройки → О программе» и в [тексте для Pages](../.github/pages/demo-privacy.html).

```sh
./gradlew -PofflineDemo=true -PpublicDemo=true -PversionCode=3002 -PversionName=0.3.0-beta.3 :app:assemblePublicDemo
```

Получится неподписанный APK. Для ручной сборки с подписью на master нужен GitHub Environment
`public-demo` с защитой ветки и подтверждением. В нём настрой секреты DEMO_KEYSTORE (файл в base64),
DEMO_STORE_PASSWORD, DEMO_KEY_ALIAS, DEMO_KEY_PASSWORD и переменную DEMO_CERT_SHA256
(64 строчных шестнадцатеричных символа). Используй отдельный постоянный ключ. Укажи увеличенный
код версии. Workflow Public offline demo проверяет APK, запускает Security и Android device tests, затем
сохраняет подписанный APK и SHA256SUMS в артефактах без публикации.
Перед выпуском проверь подписанный APK на устройстве, политику и обновление с предыдущего демо.

## Демо без сети

С JDK 21 и SDK 36 запусти `./gradlew -PofflineDemo=true :app:installDebug`.
Приложение **Finance Manager Demo** (на русском **Finance Manager Демо**) ставится отдельно как `soft.divan.financemanager.demo`.
В манифесте нет INTERNET и FirebaseInitProvider. Демо не обрабатывает локальный Firebase-конфиг. Сборка с этим флагом отключает release.
Для установки обычной версии убери флаг. Вводи только вымышленные данные.

Нажми «Открыть демо». На чистой установке проверь счёт Demo · USD с балансом 5 700 $ и 90 операций за 178 дней.
В настройках открой профиль и выбери «Сбросить демо». Android завершит процесс и удалит
данные только демопакета, включая его настройки. Запусти его снова для нового набора записей.
На чистом эмуляторе проверь вход и переход к счетам через
`./gradlew -PofflineDemo=true :app:connectedDebugAndroidTest`.


### Локальная бета

```sh
./gradlew -PofflineDemo=true -PversionCode=3000 -PversionName=0.3.0-beta.1 :app:assembleBeta
```

Файл `app/build/outputs/apk/beta/app-beta.apk` собирается с R8 без отладки и подписан локальным
debug-ключом. Он предназначен для проверки на устройстве. Публичный выпуск отключён.
Демо игнорирует API_TOKEN и YANDEX_CLIENT_ID даже при наличии локальных настроек.

Debug и beta используют один пакет демо. При совпадении ключей обновление с меньшего кода
версии сохраняет записи, включая старые счета RUB и EUR. Установка более старого debug поверх
беты может быть отклонена Android. Обычная версия приложения установлена отдельно.

**Ограничение.** Итоги по разным валютам складываются без конвертации. Например, 53 ₽,
53 $ и 53 € дают неверные 159 ₽. Проверяй итоги только на примерах в одной валюте.
Если старые записи нужны, перепиши их перед сбросом. Сброс необратим для обеих сборок демо.
