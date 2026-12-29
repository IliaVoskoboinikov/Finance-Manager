# Task board

**English** · [Русский](task-tracking.ru.md)

Finance Manager uses a [GitHub Projects board](https://github.com/users/IliaVoskoboinikov/projects/5) for personal Kanban. Four columns track work, every card has a priority and branches and PRs trigger status changes. This guide describes the workflow and how to recreate the board. The board contains the task list.

## Card lifecycle

```mermaid
flowchart LR
    new([issue created]) -->|auto-add| B[Backlog]
    B -->|"push branch feature/FM-N-…"| P[In Progress]
    P -->|"PR opened"| R[In Review]
    R -->|PR closed without merge| P
    R -->|"merge + Closes #N<br/>→ issue closed"| D[Done]
    D -->|issue reopened| B
    D -->|after 14 days| A[(archive)]
```

Only issues appear on the board. A linked PR moves the issue itself.

## Statuses

| Status | Meaning | Trigger |
|---|---|---|
| Backlog | Work has not started | Issue creation or reopening |
| In Progress | Work has started and a branch exists | First push to `feature/FM-N-…`, agent starts work, PR closes without merge or becomes a draft |
| In Review | An open, ready PR is undergoing CI and review | PR automation |
| Done | Issue closed | `Closes #N` closes the issue on merge and the built-in workflow moves the card |

There is no hard limit. Aim for at most two tasks in progress, excluding epics. Return paused work to Backlog.

## Priority

`Priority` is a project field that sorts Backlog with the next task first.

| Priority | Meaning |
|---|---|
| P0 | Current data loss, corruption, security issue or failing `master`. Start here. |
| P1 | Required before v1.0 or a noticeable bug |
| P2 | Improvement, tech debt or minor bug |
| P3 | Ideas and optional improvements |
| Empty | Awaiting weekly triage |

## Labels

| Group | Labels | Rule |
|---|---|---|
| Type | `bug`, `enhancement`, `tech-debt`, `documentation` | Exactly one |
| Area | `area:architecture`, `area:navigation`, `area:ui`, `area:data`, `area:sync`, `area:auth`, `area:security`, `area:notifications`, `area:ci`, `area:testing`, `area:release` | One or more |
| Flags | `blocked`, `needs-backend`, `needs-decision`, `epic`, `ci-failure` | As applicable |
| Off board | `dependencies` | Renovate only |

- `blocked` means work cannot proceed. Describe the blocker and add a “blocked by” dependency if another task blocks it.
- `needs-backend` means the issue requires server changes. Include «Что нужно от бэкенда» in that issue. Always pair the label and section. Keep the work on one card.
- `needs-decision` requires the owner's decision. Agents must wait.
- `epic` tracks sub-issues and progress on the parent.
- Only automation assigns `ci-failure` for a failing `master`.

## Issue keys, branches and commits

`FM-<issue number>` identifies a task. Repository autolinks turn `FM-42` into a link to #42 in commits, PRs and comments.

| Item | Format | Example |
|---|---|---|
| Branch | `feature/FM-<number>-<snake_case_name>` in Latin characters | `feature/FM-42-fix_navigation` |
| Commit | Conventional Commits with the key last, at most 72 characters to avoid PR title truncation | `fix(navigation): починить возврат с экрана счёта (FM-42)` |
| PR | `Closes #42` in the description | — |

Renovate (`renovate/…`), releases (`releases/…`) and tests (`tests/…`) use separate patterns.

## Epics and milestones

An epic is an issue with `epic` and sub-issues for a multi-step outcome. Group topics with `area:*`. Milestone `v1.0 — Google Play` tracks release requirements on the milestone page.

## Card format

Issue forms and agent-created cards use the same sections. Write the title as a Russian imperative without a prefix, e.g. «Починить балансы при смене счёта в редактировании операции».

| Type | Sections |
| :--- | :--- |
| Bug | Что происходит · Как воспроизвести · Ожидание · Где в коде · Что нужно от бэкенда · Источник |
| Feature, tech debt, epic | Зачем · Что сделать · Готово, когда · Затронутые модули · Вне задачи · Что нужно от бэкенда · Источник |

«Источник» identifies the source, e.g. FM-57, audit C3 or CI failure.

For `needs-backend`, «Что нужно от бэкенда» must specify endpoints, fields, request and response formats, status codes and data changes so the server work can be implemented from that section alone.

## Automation

| Workflow | Result | Location |
|---|---|---|
| Auto-add | Adds open issues without `dependencies` (`is:issue is:open -label:dependencies`) | Built-in |
| Item added / reopened | Status = Backlog | Built-in |
| Item closed, PR merged | Status = Done | Built-in |
| Auto-close issue | Moving to Done closes the issue | Built-in |
| Auto-archive | Archives closed items after two weeks (`is:closed updated:<@today-2w`) | Built-in |
| Auto-add sub-issues | Adds epic children | Built-in |
| Branch → In Progress | First push to `feature/FM-N-…` moves only Backlog items | `board.yml` |
| PR status and `Closes #N` | Ready PR → In Review. Draft or closed without merge → In Progress. Adds missing `Closes #N`. Reports mismatched branch names in the job summary. | `board.yml` |
| Digest | Monday Telegram report of active tasks (⏳ for a week without movement), reviews and tasks completed in the past seven days. Excludes `NOT_PLANNED`, duplicates and Backlog. Uses dates because GitHub masks values matching secrets. | `board.yml` |
| Failing `master` | Creates a P1 issue with `bug` and `ci-failure`. Repeated failures add comments. A successful run of the same workflow closes it. Only the newest run matters. | `ci-failure.yml` |
| PR link | CodeRabbit checks whether the PR closes the related issue | `.coderabbit.yaml` |

The PR template supplies `Closes #` and a CodeRabbit summary placeholder. CI (`navCheck` and Kover) and CodeRabbit (`custom_checks` and `path_instructions`) replace manual checklists.

The workflows use Python standard library and `gh` scripts under `.github/scripts/`. Use `--dry-run` to preview changes locally.

```bash
python3 .github/scripts/board.py digest
python3 .github/scripts/board.py --dry-run move "In Progress" --issue 42 --only-from Backlog
python3 .github/scripts/ci_failure.py --dry-run --run-id <RUN_ID>
python3 -m unittest discover -s .github/scripts -p 'test_*.py'
```

Board operations use `PROJECT_TOKEN`. Other operations use the Actions token with minimal permissions. Telegram uses `TG_TOKEN` and `TG_CHAT_BUILD` with optional `TG_THREAD_BOARD`.

## Weekly review

Spend around 15 minutes using board filters. Telegram excludes Backlog.

1. Use `no:priority` to assign Priority and `area:*`.
2. Review `blocked`, `needs-backend` and `needs-decision`.
3. Finish stalled work or return it to Backlog.

## Board setup

Recreate views, workflows and sorting manually.

- Fields `Status` (Backlog, In Progress, In Review, Done) and `Priority` (P0–P3). Leave option descriptions empty.
- One Board view grouped by Status and sorted by ascending Priority. Show priority, labels, sub-issue progress and linked PRs.
- Enable built-in workflows except Code changes requested, Code review approved and Pull request linked to issue.
  - Item added to project and Item reopened → Backlog.
  - Item closed and Pull request merged → Done.
  - Auto-close issue on Done.
  - Auto-add from `Finance-Manager` with `is:issue is:open -label:dependencies`.
  - Auto-archive with `is:closed updated:<@today-2w`.

Edit columns and descriptions in the UI. Replacing Status options via the API breaks built-in workflows.

## Decisions and rationale

- Personal Kanban suits one developer without sprint coordination.
- One view with filters such as `label:bug`, `label:blocked` and `milestone:"v1.0 — Google Play"` avoids duplicate views.
- Priority is a sortable field visible on cards.
- PRs update issues instead of creating duplicate cards.
- Auto-add replaces `projects:` in issue forms.
- A PAT is required because `GITHUB_TOKEN` cannot change personal boards. Fine-grained project access is limited to organizations.

## Limitations

- `PROJECT_TOKEN` is a classic PAT with `project` scope. Expiry stops automation and the digest.
- The free plan has one Auto-add rule per board. Backend access is unavailable.
- The repository is public. Report vulnerabilities through [the private process](../SECURITY.md).
- Issue forms, the PR template, scheduled digest and `workflow_run` for `ci-failure.yml` require the default branch. Branch and PR events run from the branch. Run the digest manually with `gh workflow run board.yml --ref <branch> -f dry_run=true`. Manual `ci-failure.yml` requires merge first.
- Only `feature/FM-N-…` identifies the task automatically. Other names require manual status changes.
- Fork PRs lack secrets and skip automation.

## Related tasks

[Backlog migration epic #47](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/47) covers templates and workflow (#48), automation (#49), agent rules (#50), inventory (#51), migration (#52), documentation (#53) and completion (#54).

## Key files

| File | Role |
|---|---|
| [bug.yml](../.github/ISSUE_TEMPLATE/bug.yml) | Bug form |
| [feature.yml](../.github/ISSUE_TEMPLATE/feature.yml) | Feature form |
| [tech-debt.yml](../.github/ISSUE_TEMPLATE/tech-debt.yml) | Tech debt form |
| [config.yml](../.github/ISSUE_TEMPLATE/config.yml) | Blank issues and board link |
| [PR template](../.github/pull_request_template.md) | `Closes #` and CodeRabbit summary |
| [board.yml](../.github/workflows/board.yml) | Branches, PRs and digest |
| [ci-failure.yml](../.github/workflows/ci-failure.yml) | Failing master issue |
| [Agent rules](./agents/task-board.md) | Cards and status changes |
| [board.py](../.github/scripts/board.py) | `add`, `move`, `priority`, `pr-sync` and `digest` |
| [ci_failure.py](../.github/scripts/ci_failure.py) | Create, update and close CI issues |
| [test_board.py](../.github/scripts/test_board.py) | Script logic tests |
| [Telegram action](../.github/actions/send-message-tg/action.yml) | Send text |
| [CodeRabbit](../.coderabbit.yaml) | `issue_assessment` |
| [Renovate](../.github/renovate.json5) | `dependencies` keeps the dashboard off the board |
