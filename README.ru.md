<p align="center">
  <img src="docs/images/icon.png" width="96" alt="Иконка Finance Manager">
</p>

<h1 align="center">Finance Manager</h1>

<p align="center">
  Offline-first Android-приложение для учёта личных финансов — витрина мультимодульной Clean
  Architecture, в которой архитектуру держит CI, а не код-ревью.
</p>

<p align="center">
  <a href="https://github.com/IliaVoskoboinikov/Finance-Manager/actions/workflows/ci.yml"><img src="https://github.com/IliaVoskoboinikov/Finance-Manager/actions/workflows/ci.yml/badge.svg?branch=master" alt="CI"></a>
  <a href="https://github.com/IliaVoskoboinikov/Finance-Manager/actions/workflows/security.yml"><img src="https://github.com/IliaVoskoboinikov/Finance-Manager/actions/workflows/security.yml/badge.svg?branch=master" alt="Security"></a>
  <a href="LICENSE"><img src="https://img.shields.io/github/license/IliaVoskoboinikov/Finance-Manager" alt="Лицензия"></a>
  <img src="https://img.shields.io/badge/minSdk-26-brightgreen" alt="minSdk 26">
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin, Jetpack Compose">
  <a href="https://github.com/IliaVoskoboinikov/Finance-Manager/releases"><img src="https://img.shields.io/github/v/release/IliaVoskoboinikov/Finance-Manager?include_prereleases&label=release" alt="Последний релиз"></a>
  <a href="https://github.com/IliaVoskoboinikov/Finance-Manager/stargazers"><img src="https://img.shields.io/github/stars/IliaVoskoboinikov/Finance-Manager?style=flat" alt="Звёзды"></a>
</p>

<p align="center">
  <a href="README.md">English</a> · <b>Русский</b>
</p>

[Preview APK v.0.2.0](https://github.com/IliaVoskoboinikov/Finance-Manager/releases/tag/v.0.2.0) · [Сборка](#как-запустить) · [Галерея](https://iliavoskoboinikov.github.io/Finance-Manager/) · [Архитектура](#архитектура) · [Студентам · технические статьи](docs/learn.ru.md) · [Первая задача](docs/first-issues.ru.md) · [Обсуждения](https://github.com/IliaVoskoboinikov/Finance-Manager/discussions)

> **Используй только тестовые данные.** В v.0.2.0 после завершения процесса блокировка PIN может не сработать. Обновление может удалить записи. Вход через Яндекс ID недоступен.

Выбери гостевой режим, создай счёт с нулевым балансом, внеси доход 1000 ₽ и расход 150 ₽. Проверь баланс 850 ₽, историю и аналитику без сети.

![Downloads](https://img.shields.io/github/downloads/IliaVoskoboinikov/Finance-Manager/total) Счётчик учитывает скачивания файлов всех релизов, включая повторные. Число активных пользователей неизвестно.

## Скриншоты

<p align="center">
  <img src="docs/screens/ru/expenses.png" width="30%" alt="История расходов">
  <img src="docs/screens/ru/income.png" width="30%" alt="История доходов">
  <img src="docs/screens/ru/accounts.png" width="30%" alt="Мои счета">
</p>
<p align="center">
  <img src="docs/screens/ru/analytics.png" width="30%" alt="Аналитика">
  <img src="docs/screens/ru/category.png" width="30%" alt="Категории">
  <img src="docs/screens/ru/settings.png" width="30%" alt="Настройки">
</p>

Все экраны и все `@Preview` приложения CI рендерит в
[карту навигации и галерею превью](https://iliavoskoboinikov.github.io/Finance-Manager/).

## Скачать

Для Android 8.0+ скачай `app-release.apk` из [GitHub Releases](https://github.com/IliaVoskoboinikov/Finance-Manager/releases). Используй только тестовые данные. Перед обновлением сохрани записи вручную. Ниже описана ветка `master`. Исправление [PIN после завершения процесса](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/136) отсутствует в v.0.2.0.

<!-- Сюда — бейдж Google Play после публикации (FM-211). -->

## Возможности

- **Учёт операций:** доходы и расходы с привязкой к счетам и категориям, история операций.
- **Счета и категории:** счета с балансом и валютой, предопределённые категории.
- **Аналитика:** сводка по периодам, разбор по категориям и счетам.
- **Синхронизация:** фоновая через WorkManager (`:sync`) с настраиваемым интервалом; без сети
  приложение работает полностью.
- **Безопасность:** PIN-код и биометрия (`feature:security`); вход по логину, через Яндекс ID или
  гостевой режим.
- **Персонализация:** тема и дизайн-настройки (`feature:design-app`), язык приложения
  (`feature:languages`), вибрация и звуки (`feature:haptics`, `feature:sounds`).

## Чем интересен проект

Предметная область — личные финансы, но смысл проекта в том, как он построен.

- **Offline-first синхронизация.** Room — единственный источник правды, UI наблюдает его через
  `Flow`, сеть нужна только фоновому синку (WorkManager): раздельные `localId` / `serverId`, мягкое
  удаление, порядок категории → счета → операции, last-write-wins. → [docs/synchronization.md](docs/synchronization.ru.md)
- **Карта навигации из аннотаций.** Экраны Navigation 3 разнесены по фича-модулям; аннотации
  `@NavDestination` / `@NavEdge` при сборке превращаются в граф, и CI падает, если граф разошёлся с
  закоммиченным бейзлайном. → [docs/nav-graph.md](docs/nav-graph.ru.md)
- **Архитектура как падающая сборка.** [Aalekh](docs/aalekh.ru.md) проверяет слои, изоляцию фич,
  reachability и циклы графа модулей; [Konsist](konsist/README.ru.md) — где лежит код (use case,
  entity, DTO, ViewModel); `assertModuleGraph` запрещает рёбра `:impl → :impl`.
- **Свои lint-правила.** Модуль [`:lint`](lint/README.ru.md) добавляет проектные проверки Android Lint,
  например запрет `java.util.Date` / `Calendar` в пользу `java.time`.
- **Convention plugins.** Каждый модуль настраивается плагином `soft.divan.*` из
  [`build-logic`](build-logic/README.ru.md); сами плагины покрыты тестами на Gradle TestKit.
- **Гейт покрытия.** Kover роняет CI, если покрытие строк тестируемого кода (без UI и
  сгенерированного) опускается ниже 70%; ориентир — 90%, без кода ради цифры.
  → [docs/testing.md](docs/testing.ru.md)
- **Ошибки как значения.** Доменный слой не бросает исключений через границы: репозитории и use
  case возвращают `DomainResult` с sealed `DomainError`. → [docs/domain-result.md](docs/domain-result.ru.md)
- **Своя криптография.** [`CryptoManager`](core/security/README.ru.md) (AES/GCM + Android KeyStore)
  шифрует JWT; PIN перед шифрованием хешируется PBKDF2 с солью.

## Архитектура

Clean Architecture + MVVM + однонаправленный поток данных; модули `app`, `core:*` и `feature:*`,
у каждой фичи публичный `:api` (ключи навигации, `FeatureApi`) и закрытый `:impl`.

```mermaid
flowchart TB
    app[":app<br/>корневая навигация, сборка DI"]
    subgraph features["feature:*"]
        impl[":impl<br/>Compose UI, ViewModel"]
        api[":api<br/>NavKey, FeatureApi"]
        other[":other-feature:api"]
    end
    subgraph core["core:*"]
        domain["core:domain<br/>чистый Kotlin: сущности, use case,<br/>интерфейсы репозиториев"]
        data["core:data<br/>репозитории, менеджеры синка"]
        db["core:database<br/>Room"]
        net["core:network<br/>Retrofit, OkHttp"]
        infra["core:uikit · core:security · core:auth · …"]
    end
    sync[":sync<br/>WorkManager"]

    app --> impl
    app --> api
    impl --> api
    impl --> other
    impl --> domain
    impl --> infra
    data --> domain
    data --> db
    data --> net
    sync --> data
    app --> data
    app --> sync
```

- [Архитектура](docs/architecture.ru.md) и [модуляризация](docs/modularization.ru.md) — слои, потоки
  данных, правила модулей; [все модули](docs/modules.ru.md) со ссылками на их README.
- [Полный граф модулей](docs/graphs/modules_prodget/all_modules.png) (картинка) и интерактивный
  [отчёт архитектуры](https://iliavoskoboinikov.github.io/Finance-Manager/architecture/).
- [Устройство Navigation 3](docs/navigation3.ru.md) и
  [карта навигации](https://iliavoskoboinikov.github.io/Finance-Manager/nav-graph/nav-graph.html).

## Технологии

| Область | Библиотеки и инструменты |
|---------|--------------------------|
| Язык | Kotlin, Coroutines, Flow |
| UI | Jetpack Compose, Material 3, свои компоненты в `core:uikit` |
| Навигация | Navigation 3 (`NavKey` + `NavDisplay`), kotlinx.serialization |
| DI | Dagger Hilt |
| Хранение | Room, DataStore |
| Сеть | Retrofit, OkHttp, Gson; свои interceptor'ы (Auth, Retry, NetworkConnection, Logging) |
| Фоновая работа | WorkManager |
| Безопасность | Android KeyStore, AES/GCM, PBKDF2 |
| Firebase | Crashlytics, Cloud Messaging (необязательно, см. ниже) |
| Тесты | JUnit 4, MockK, AssertJ, Robolectric, kotlinx-coroutines-test, Gradle TestKit |
| Качество | Detekt + compose-rules, ktlint, Android Lint + свои правила, Konsist, Kover, Aalekh, dependency-guard |

Версии библиотек — только в [`gradle/libs.versions.toml`](gradle/libs.versions.toml), обновляет их Renovate.

## Как запустить

Для [демо без сети](app/README.ru.md#демо-без-сети) подключи устройство Android 8+ и выполни в чистом клоне `./gradlew -PofflineDemo=true :app:installDebug`. В **Finance Manager Демо** нажми **Открыть демо**. Для сброса выбери **Настройки → Профиль → Сбросить демо** и открой приложение заново.

Нужны **JDK 21** и свежая стабильная Android Studio (или Android SDK с `ANDROID_HOME`).

```bash
git clone https://github.com/IliaVoskoboinikov/Finance-Manager.git
cd Finance-Manager
./gradlew :app:installDebug      # собрать и поставить debug-сборку
./gradlew testDebugUnitTest      # юнит-тесты
```

Секреты не нужны: свежий клон собирается и запускается в гостевом режиме. Необязательная
настройка (`local.properties` или переменные окружения, в git не попадают):

| Ключ / файл | Что включает |
|-------------|--------------|
| `app/google-services.json` | Crashlytics и пуш-уведомления; без него сборка пишет предупреждение |
| `YANDEX_CLIENT_ID` | вход через Яндекс ID |

Остальные команды — покрытие, отчёты, графы, рецепты ADB: [docs/commands.md](docs/commands.ru.md).

## Гейты качества

Каждый PR проходит отдельными джобами CI: сборку, юнит-тесты, покрытие Kover ≥ 70%, Android Lint,
Detekt, ktlint, проверку архитектуры Aalekh, проверку графа модулей, проверку графа навигации,
`dependency-guard` (бейзлайн релизного classpath) и поиск секретов. Правка только Markdown
пропускает джобы кода. Подробно — [docs/ci-cd.md](docs/ci-cd.ru.md).

## Документация

**[Разработка с ChatGPT и Codex](docs/chatgpt.ru.md)** · [English](docs/chatgpt.ru.md)
— как настроить окружение, взять задачу FM, проверить изменения и разобрать PR.

Проектные документы на двух языках — в [`docs/`](docs/README.ru.md). Начать стоит с
[архитектуры](docs/architecture.ru.md), [синхронизации](docs/synchronization.ru.md) и [CI/CD](docs/ci-cd.ru.md).

## Задачи и планы

Задачи, баги и идеи ведутся на [доске задач](https://github.com/users/IliaVoskoboinikov/projects/5).
Путь к первому релизу — [milestone «v1.0 — Google Play»](https://github.com/IliaVoskoboinikov/Finance-Manager/milestone/1),
порядок работ записан в его описании. Как устроен процесс — [docs/task-tracking.md](docs/task-tracking.ru.md).

Продуктовые планы после релиза: [экспорт](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/114)
и [импорт](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/115) данных,
[подробная аналитика](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/116),
[онбординг](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/117),
[бюджеты по категориям](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/118),
[мультивалютность](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/62).

## Участие

Вопросы и идеи — в [Discussions](https://github.com/IliaVoskoboinikov/Finance-Manager/discussions);
баги — в [issues](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/new/choose); уязвимости —
только приватно, см. [SECURITY.md](SECURITY.ru.md). Как собрать, проверить и прислать изменение —
[CONTRIBUTING.md](CONTRIBUTING.ru.md).

## Лицензия

Проект распространяется по лицензии [Apache License 2.0](LICENSE).
Copyright 2025 Ilia Voskoboinikov.

---

<p align="center">Проект оказался полезен? Поставьте ⭐ — так его проще найти другим.</p>
