# Доска задач

[English](SKILL.md) · **Русский**

Правила — `docs/agents/task-board.md`, процесс — `docs/task-tracking.md`. Используй `.github/scripts/board.py`. Скрипт находит доску и поля по именам. Для предварительного просмотра ставь `--dry-run` перед командой.

Запускай из корня с авторизованным `gh` и доступом к Projects. Для репетиции используй обезличенные данные. Даже dry run может обращаться к GitHub.

## Сводка

```bash
python3 .github/scripts/board.py digest
```

Перед началом проверь «🔨 В работе». Эпики не учитываются.

## Создание карточки

1. Проверь дубли через `gh issue list --repo IliaVoskoboinikov/Finance-Manager --state all --search "<keywords>"`.
2. Покажи черновик и дождись явного согласия.

```
   Заголовок: Починить балансы при смене счёта в редактировании операции
   Лейблы: bug, area:data
   Приоритет: P1
   Тело:
   ### Что происходит
   …
   ```

3. Запиши тело во временный файл. Укажи один тип, одну или несколько областей `area:*` и применимые флаги.

```bash
   gh issue create --repo IliaVoskoboinikov/Finance-Manager \
     --title "Починить балансы при смене счёта в редактировании операции" \
     --label bug --label area:data --body-file <scratch>/body.md
   ```

4. Добавь карточку с приоритетом. Повтор безопасен. Auto-add добавляет открытые задачи без приоритета.

```bash
   python3 .github/scripts/board.py add N --priority P1
   ```

5. Сообщи `FM-N «название»` и ссылку.

Разделы на русском с заголовками `### `.

| Type | Sections |
| :--- | :--- |
| `bug` | Что происходит · Как воспроизвести · Ожидание · Где в коде · Что нужно от бэкенда · Источник |
| `enhancement`, `tech-debt`, `documentation`, epic | Зачем · Что сделать · Готово, когда · Затронутые модули · Вне задачи · Что нужно от бэкенда · Источник |

Раздел «Что нужно от бэкенда» обязателен при `needs-backend` и используется только с этой меткой. Отдельная серверная карточка не нужна.

## Эпик и подзадачи

```bash
P=$(gh issue view <EPIC> --repo IliaVoskoboinikov/Finance-Manager --json id --jq .id)
C=$(gh issue view <PART> --repo IliaVoskoboinikov/Finance-Manager --json id --jq .id)
gh api graphql -f query='mutation($p:ID!,$c:ID!){addSubIssue(input:{issueId:$p,subIssueId:$c}){subIssue{number}}}' -f p="$P" -f c="$C"
```

## Взять задачу

1. Прочитай `gh issue view N --repo IliaVoskoboinikov/Finance-Manager`. При `needs-decision` остановись и спроси пользователя. При `blocked` укажи причину.
2. Проверь digest. Если в работе две и более задачи без учёта эпиков, предупреди пользователя.
3. Переведи карточку.

```bash
   python3 .github/scripts/board.py move "In Progress" --issue N --only-from Backlog
   ```

4. Предложи ветку `feature/FM-N-<snake_case_name>`. Создавай по просьбе пользователя согласно `fm-task`. Остальные операции Git выполняет пользователь.

## Другие переходы

```bash
python3 .github/scripts/board.py move "Backlog" --issue N        # work stopped before a PR
python3 .github/scripts/board.py priority N P2                   # only after the user agreed
```

Автоматизация выставляет In Review после открытия PR и Done после слияния с `Closes #N`. Не закрывай issue и не выставляй Done вручную.

## Отчёт

Укажи ключ и название, статус, ветку `feature/FM-N-…`, сообщение коммита с `(FM-N)` и черновики следующих карточек.
