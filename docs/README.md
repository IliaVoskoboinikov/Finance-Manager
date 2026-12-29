# Finance Manager – Documentation

**English** · [Русский](README.ru.md)

How architecture, modules, data, navigation, security and quality checks work in Finance Manager.
See the [task board](https://github.com/users/IliaVoskoboinikov/projects/5) for tasks and plans.

[Learn Android engineering](learn.md) · [First issues](first-issues.md) · [Working with Codex](ai-assisted-development.md)

## Architecture and modules

- [Architecture](./architecture.md) — layers, data flows and patterns.
- [Modularization](./modularization.md) — structure, dependencies and design choices.
- [Modules](./modules.md) — module list and READMEs.
- [Aalekh](./aalekh.md) — layers, feature isolation, reachability (`aalekhCheck`), metrics, reports and PR diffs.
- [DomainResult and errors](./domain-result.md) — domain results and error handling.

## Data and synchronization

- [Local database](./bd.md) — entities, relationships, schema version and migrations.
- [Form drafts](./form-drafts.md) — restoring input and removing drafts.

- [Synchronization](./synchronization.md) — background data sync.
- [Outbox](./outbox.md) — how local changes reach the server.
- [Idempotency](./idempotency.md) — ACKs, deduplication, keys and read-back on retries.
- [Post-commit sync](./post-commit-sync.md) — deferring network writes until the database transaction commits.
- [Account status and archiving](./account-archive.md) — status model, deletion and ghost accounts.
- [Notifications](./notifications.md) — inactivity reminders, receiving and targeting push notifications.

## Navigation

- [Navigation 3](./navigation3.md) — `androidx.navigation3` keys, graph assembly and tab stacks.
- [Navigation graph](./nav-graph.md) — generating the screen map from annotations with `compose-nav-graph`, `navDump` and `navCheck`.

## Security and authentication

- [Authentication and sessions](./auth.md) — JWT and session state.
- [Local encryption](./encryption.md) — SQLCipher, DEK/KEK envelopes, key protection, threat model, `DatabaseHolder`, data states, PIN, biometrics, wiping and recovery.
- [Dependency vulnerabilities](./dependency-vulnerabilities.md) — Dependabot alerts, build tooling and security constraints.

## Quality and CI

- [Testing and coverage](./testing.md) — test levels, MockK, Robolectric, TestKit, Kover and commands.
- [CI/CD](./ci-cd.md) — GitHub Actions, composite actions, secrets, release pipeline and GitHub Pages.
- [Commands](./commands.md) — builds, tests, coverage, lint, graphs, ADB and report paths.

## Process

- [Contributing](../CONTRIBUTING.md), [code of conduct](../CODE_OF_CONDUCT.md), [reporting vulnerabilities](../SECURITY.md) and [README](../README.md).
- [Task board](./task-tracking.md) — statuses, priorities, labels, `FM-N` keys, branches, automation and setup.
- [Developing with ChatGPT and Codex](./chatgpt.md) — examples and checks from the first prompt to PR review.
- [Codex setup](./agents/codex.md) — fresh clone, FM workflows, restrictions and migration.
- [Project instructions](../AGENTS.md) — module map, rules and tests. [Codex roles](./agents/subagents.md) — CI, architecture, security and CodeRabbit.

## Writing a document

- Start with a title and two or three lines about scope and audience. Add a diagram and core sections, then decisions and rationale, limitations, related issues and key files. Omit empty sections.
- GitHub generates the table of contents.
- Explain how and why the system works. Keep tasks and checklists on the board. Link issues explicitly, e.g. `[FM-42](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/42)`. A bare `#42` in repository files does not become a link.
- Add new documents to the appropriate section here.
- Write the main file in English and keep the Russian translation alongside it with the `.ru.md` suffix. Update both together. Add reciprocal links after the title or front matter. Keep the Russian issue template in `.github/translations/` to avoid a second form.
