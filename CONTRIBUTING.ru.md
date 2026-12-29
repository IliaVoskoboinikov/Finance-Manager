# Участие в Finance Manager

[English](CONTRIBUTING.md) · **Русский**

Спасибо за интерес к проекту! Finance Manager поддерживает один разработчик. Процесс простой, все изменения проходят одинаковые проверки CI.

- Вопросы и идеи — [Discussions](https://github.com/IliaVoskoboinikov/Finance-Manager/discussions).
- Баги и предложения — [issues](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/new/choose) по шаблону.
- Уязвимости — только приватно, см. [SECURITY.ru.md](SECURITY.ru.md).

Участники соблюдают [кодекс поведения](CODE_OF_CONDUCT.ru.md).

## Язык

Обновляй [документацию](docs/README.ru.md) на английском и русском вместе. Карточки, KDoc и сообщения коммитов пиши на русском. Принимаются также задачи и PR на английском.

## От форка до первого ревью

Выбери [первую задачу](docs/first-issues.ru.md) и уточни у [@IliaVoskoboinikov](https://github.com/IliaVoskoboinikov) в issue, свободна ли она. В Discussions можно задавать вопросы на английском и русском. Создай форк, подставь свой логин вместо YOUR_LOGIN и замени задачу в примере.

```bash
git clone https://github.com/YOUR_LOGIN/Finance-Manager.git
cd Finance-Manager
git remote add upstream https://github.com/IliaVoskoboinikov/Finance-Manager.git
git fetch upstream master
git switch -c feature/FM-92-sdk_names upstream/master
./gradlew :app:assembleDebug
```

Установи SDK 36. Проверь гостевой режим на эмуляторе API 26+. Используй вымышленные данные. Исключи ключи подписи, личные записи и локальные настройки из diff. После проверок добавь только свои изменения, проверь `git diff --cached`, сделай коммит и выполни `git push -u origin HEAD`.

Открой PR в `master` исходного репозитория. Опиши воспроизведение проблемы, выполненные тесты и пропуски. Для UI приложи скриншоты до и после с вымышленными данными. Для запуска CI из форка может понадобиться одобрение. Отправляй исправления в ту же ветку. Объясняй несогласие с замечаниями. Решение о слиянии принимает сопровождающий.

## Сборка

Нужны JDK 21 и актуальная стабильная Android Studio или Android SDK с `ANDROID_HOME`.

```bash
git clone https://github.com/IliaVoskoboinikov/Finance-Manager.git
cd Finance-Manager
./gradlew :app:installDebug
```

Для debug секреты не нужны. Необязательные значения хранятся в `local.properties`, который исключён из Git.

| Ключ или файл | Без него |
|---|---|
| `app/google-services.json` | Нет Crashlytics и push, сборка выдаёт предупреждение |
| `YANDEX_CLIENT_ID` | Вход через Яндекс недоступен, гостевой режим работает |
| `API_TOKEN` | Пока не используется приложением |

См. [команды](docs/commands.ru.md) для тестов, покрытия, отчётов и ADB.

## Перед открытием PR

1. Выбери задачу на [доске](https://github.com/users/IliaVoskoboinikov/projects/5). Для изменений крупнее мелкого исправления сначала открой задачу и согласуй подход.
2. Назови ветку `feature/FM-<issue number>-<snake_case_name>`, например `feature/FM-42-fix_navigation`.
3. Следуй [Conventional Commits](https://www.conventionalcommits.org/) для коммитов и заголовка PR. Формат `type(scope): description (FM-42)`, до 72 символов.
4. Укажи `Closes #42` для полного исправления или `Part of #42` для частичного. Проверь описание после открытия PR из форка, поскольку автоматизация доски его пропускает. В основном репозитории после автоматизации удали ошибочно добавленную команду закрытия.
5. Запусти проверки CI для своего изменения.

```bash
   ./gradlew assembleDebug testDebugUnitTest :core:domain:test :konsist:test :lint:test
   ./gradlew ktlintCheck detekt lint
   ./gradlew :koverVerifyFull                # line coverage of testable code ≥ 70%
   ./gradlew :app:dependencyGuard :app:assertModuleGraph aalekhCheck navCheck
   ```

См. [список блокирующих проверок](docs/ci-cd.ru.md).

## Правила проекта

- `feature:*:impl` зависит только от своего `:api`, `core:*` и `:api` других фич. Зависимость от чужого `:impl` запрещена (`assertModuleGraph`, Aalekh).
- `core:domain` — чистый Kotlin. Возвращай `DomainResult`, исключения не должны пересекать границы слоёв. См. [DomainResult](docs/domain-result.ru.md).
- Room — единственный источник данных. DTO и сущности остаются в data (Konsist).
- Разметь экраны и переходы через `@NavDestination`, `@NavEdge`, `@NavPreview`. Обнови бейзлайны через `./gradlew navDump`. См. [граф](docs/nav-graph.ru.md).
- Покрой новую логику вне UI unit-тестами. Добавь `@Preview` для новых компонентов UI.
- Версии библиотек хранятся только в `gradle/libs.versions.toml`. Для новой зависимости запусти `./gradlew :app:dependencyGuardBaseline` и проверь diff.

Подробные правила для разработчиков и агентов — в [docs/agents](docs/agents/).

## Лицензия

Участвуя в проекте, ты соглашаешься с лицензированием своих материалов по [Apache License 2.0](LICENSE).
