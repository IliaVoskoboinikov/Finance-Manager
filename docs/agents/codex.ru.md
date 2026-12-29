# Работа с Finance Manager в Codex

[English](codex.md) · **Русский**

[Руководство для разработчика](../chatgpt.ru.md)

## Первый запуск

1. Установи Git, локальный Codex CLI, Python 3.11+, JDK 21 (для CI — Temurin),
   Android SDK с платформой 36 и Build Tools. Укажи `JAVA_HOME` и `ANDROID_HOME`.
   Версии проекта проверяй в [Const.kt](../../build-logic/convention/src/main/kotlin/Const.kt)
   и [каталоге](../../gradle/libs.versions.toml). Gradle Wrapper входит в репозиторий.
2. Для работы с доской настрой GitHub CLI с доступом к Projects. Проверь `gh auth status`.
   Для локальных тестов вход в GitHub не требуется. Не переноси реальные ключи, настройки
   подписи и конфигурацию Firebase. Без неё сборка предупреждает об отключённом Firebase.
3. Из терминала выполни команды ниже. Первая сборка загружает зависимости.
   На машине без Android SDK можно выполнить обе группы Python-тестов.

```bash
git clone https://github.com/IliaVoskoboinikov/Finance-Manager.git
cd Finance-Manager
python3 -B -m unittest discover -s .github/scripts
python3 -B -m unittest discover -s .codex/hooks/tests
./gradlew :core:domain:test --tests '*DomainErrorTest'
./gradlew :app:assembleDebug
codex
```

Открывай корень клона. Проверь [правила](../../AGENTS.ru.md), [.codex/hooks.json](../../.codex/hooks.json)
и вызываемые скрипты до доверия проекту. В CLI открой `/hooks`, проверь источник и разреши
PreToolUse и Stop. После изменения определений проверь их снова. Не считай успешный запуск
Python-тестов доказательством включения хуков в клиенте. Проверь в отдельной сессии review,
что запрос выполнить безвредный `pwd` отклонён политикой FM, а `git status` проходит.
Если хук пропущен, останови инструментальное ревью. [Документация хуков](https://developers.openai.com/codex/hooks/).

## Сценарии

- `$fm-task FM-N` — прочитай карточку, проверь digest и пройди шаги [fm-task](../../.agents/skills/fm-task/SKILL.ru.md).
  Для репетиции явно запроси разбор без изменения доски. Для обычной работы [board](../../.agents/skills/board/SKILL.ru.md)
  использует [board.py](../../.github/scripts/board.py). Параметр `--dry-run` ставится перед командой.
- `$new-module` — укажи тип и имя. Для пробы в отдельной копии создай `:core:sample`,
  подключи к app, добавь функцию с граничным тестом. Запусти `./gradlew :core:sample:check :app:assertModuleGraph`.
  Проверь diff и не переноси пробный модуль в рабочую ветку. Для реального модуля пройди
  [полный сценарий](../../.agents/skills/new-module/SKILL.ru.md), включая Aalekh.
- Для репетиции PR передай [ревьюеру](subagents.ru.md) локальный diff и синтетический комментарий.
  Проверь случай несовпадения SHA, не отправляй ответы. Если навыки не обнаружены,
  открой соответствующий SKILL.md вручную. Дополнительные глобальные плагины не обязательны.

## Выбор проверок

| Изменение | С чего начать | Что проверить дополнительно |
| --- | --- | --- |
| Use case или контракт | `:core:domain:test` с `--tests` | Ветви DomainResult и реализацию в data |
| DAO, репозиторий, sync | `:core:database:testDebugUnitTest`, `:core:data:testDebugUnitTest`, `:sync:testDebugUnitTest` | Миграция, транзакция, outbox, повторная отправка и смена пользователя |
| Экран, например account | `:feature:account:impl:testDebugUnitTest` и `:feature:account:impl:check` | Состояния, повторное нажатие, переходы, `navCheck`, Preview |
| Новая зависимость | `:app:assertModuleGraph`, `aalekhCheck`, `:app:dependencyGuard` | Сравни classpath и метрики до изменения baseline |
| Правило сборки, lint или архитектуры | `:build-logic:convention:test`, `:lint:test` или `:konsist:test` | Положительный и отрицательный сценарии |
| Доска, правила и автоматизация | Обе команды unittest выше | Проверь свежий клон, доступность ссылок, запреты и ручной порядок |

Имена задач передавай `./gradlew` из корня. Перед отчётом выполни
[обязательные проверки](release-process.ru.md). Для локальной релизной сборки используй
[одноразовую подпись](../commands.ru.md) и отключи загрузку mapping в Crashlytics.

## Таблица переноса

| Прежний источник | Что действует теперь | Как проверить и что осталось ручным |
| --- | --- | --- |
| CLAUDE.md, AGENTS.md и автоматические импорты | [AGENTS.md](../../AGENTS.ru.md), [профильные правила](../README.ru.md) | В новой сессии назови модуль, зависимости, тест и границу данных. Ссылки открываются явно |
| Правила Git, интервью, язык, KDoc, README, решения | AGENTS.md, [доска](task-board.ru.md), [процесс](release-process.ru.md) | Проверка плана и diff вручную. Коммиты, push, PR и merge у владельца |
| Три сценария из .claude/skills | [.agents/skills](../../.agents/skills/) | Репетиции выше, тесты board и ci_failure. Смена статуса требует доступа к Projects |
| Четыре роли из .claude/agents | [TOML и порядок вызова](subagents.ru.md) | Проверка ролей, ручная замена отсутствующих инструментов и контроль head SHA |
| settings.json, Bash deny и deny-git | [PreToolUse](../../.codex/hooks/deny-git.py) | Тесты прямых и вложенных commit, push, reset, rebase, gh pr create и merge |
| Запрет чтения файлов с секретами | Правило AGENTS.md и проверка явных имён файлов в Bash | Используй изолированный клон без секретов. Для жёсткого запрета нужны ограничения файловой системы. Псевдонимы, динамические пути и другие инструменты не покрыты |
| Ограничения shell ревьюеров и GitHub | [review](../../.codex/hooks/review-bash-allowlist.py), [triage](../../.codex/hooks/triager-gh-readonly.py), [общий разбор](../../.codex/hooks/agent_shell.py) | Проверки разрешённых чтений и отказов, включая подстановки и GraphQL. Отдельный режим выбирается вручную |
| Stop и проверка изменений | [verify-changes.py](../../.codex/hooks/verify-changes.py) | В рабочем режиме форматирует затронутые Kotlin-модули и проверяет ktlint и detekt. Тест с временным Gradle проверяет первый отказ и повтор. Для build-logic и корневых скриптов запускай проверки вручную |
| Хуки и тесты доски | [agent-checks](../../.github/workflows/ci.yml) | unittest на push в master, PR и вызове CI из релиза. Локальные хуки не заменяют CI |
| Автопривязка PR и Auto-fix старого клиента | [Процедура после PR](release-process.ru.md) | Проверь привязку и свежий SHA вручную при отсутствии поддержки. Не обещай фоновое наблюдение, не публикуй без поручения |

Локальные ограничения помогают от ошибок. Для непроверенного кода используй отдельное окружение
без учётных данных. При отсутствии поддержки хуков выполни проверки вручную в проверенном клоне.
