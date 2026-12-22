# ChatGPT and Codex in Finance Manager

**English** · [Русский](chatgpt.ru.md)

Use this guide to investigate a board issue, change the Android app and verify the result before opening a PR.
The examples start from a fresh chat and a separate clone. You can follow them without prior conversations.

```mermaid
flowchart TD
    A["FM-N issue"] --> B["Codex reads project rules and code"]
    B --> C{"Does the plan need approval?"}
    C -->|Yes| D["Developer checks scope and risks"]
    D --> E["Change and tests"]
    C -->|No| E
    E --> F["Local checks and review"]
    F -->|Findings| E
    F -->|Ready| G["Developer commits, pushes and opens a PR"]
    G --> H["CI and CodeRabbit on the current SHA"]
    H -->|Fix needed| E
```

## Choose the right workspace

| Task | Tool | What to provide |
| --- | --- | --- |
| Clarify a requirement, investigate an error or compare approaches | ChatGPT | Expected and actual behavior, a sanitized example and constraints |
| Trace calls, edit code or run Gradle | Local Codex | The intended checkout root, issue number and allowed actions |
| Check an issue or PR | GitHub and GitHub Projects | Issue or PR number, plus the latest head SHA for review |
| Verify a push | GitHub Actions | Branch and workflow run. Local results describe the working tree |

If you use [Projects in ChatGPT](https://help.openai.com/en/articles/10169521-projects-in-chatgpt),
keep Finance Manager discussions together and add short response instructions. For example, ask
ChatGPT to distinguish acceptance criteria from suggestions and give reproduction steps for each bug.
An uploaded file is a snapshot. Ask Codex to check conclusions against the current branch before editing.
Verify which checkout, GitHub account and terminal the session can actually access.

## First run

Install Git, Codex CLI, Python 3.11+, JDK 21 and the Android SDK with platform 36.
Set `JAVA_HOME` and `ANDROID_HOME`. Board operations require GitHub CLI with Projects access.
If you already have a clone, open its root and start at `git status`.

```bash
git clone https://github.com/IliaVoskoboinikov/Finance-Manager.git
cd Finance-Manager
git status -sb
python3 -B -m unittest discover -s .github/scripts
python3 -B -m unittest discover -s .codex/hooks/tests
./gradlew :core:domain:test --tests '*DomainErrorTest'
codex
```

Both Python suites should finish with `OK` and Gradle with `BUILD SUCCESSFUL`.
The first suite checks board logic offline. The second covers configuration, links and hooks.
Run `./gradlew :app:assembleDebug` to build the APK. Keep production credentials and Firebase
configuration out of the test checkout.

Start a new session with a read-only request.

> Identify the repository root and branch, list uncommitted files and read AGENTS.md.
> Where does the app save a transaction? Which checks would cover a change? Make no edits yet.

Compare the result with Android Studio. If the branch differs, select the intended checkout first.
Leave unrelated edits untouched. Use a separate working copy for independent tasks.

## From issue to implementation

Replace N with the **issue** number. The PR number may differ. The standard workflow takes
the issue into progress, so state explicitly when you only want an estimate.

> Assess FM-N without changing the board or files. List acceptance criteria, affected modules,
> risks and questions the code cannot answer.

When you are ready, specify whether to create a branch.

> $fm-task FM-N. Start the task. If the working tree is clean, create a branch from
> origin/master. Show me the plan and checks first. Leave commits, pushes and the PR to me.

A [skill](https://developers.openai.com/codex/skills/) describes a repeatable workflow.
`/fm - N` is project shorthand. If the client treats it as an unknown command,
ask it to “Take FM-N using .agents/skills/fm-task/SKILL.md”.

| Skill | Purpose | Decision point |
| --- | --- | --- |
| `$board` | Show the digest, check duplicates and draft an issue | Approve the wording and labels before creation |
| `$fm-task` | Read the issue, move Backlog to In Progress and follow through to the report | Resolve needs-decision first. Identify the dependency for blocked issues |
| `$new-module` | Select a core or feature layout, dependencies and checks | Identify the consumer and explain why an existing module cannot serve it |

Approve the plan before a change spans files or introduces a pattern, database, sync,
navigation or API change. A useful plan names the files, observable outcome and verification.
For bugs, start with a test that fails before the fix.

## Example. Tapping Save twice

Suppose two quick taps create duplicate transactions. This is a practice scenario.
First establish whether the current branch reproduces it.

> Trace Save from the screen in feature/transaction/impl to the Room write.
> Check a second tap during the write, another just after success before the screen closes,
> and a retry after failure. Report the use case call count for each case.

The first two cases should each produce one write. A failed attempt must allow a retry.
A test covering only concurrent calls misses the window after success. Compare with
[the repeated tap rule](agents/architecture.md). Start with the first command for a
ViewModel change. Add the second if the repository implementation changed.

```bash
./gradlew :feature:transaction:impl:testDebugUnitTest
./gradlew :core:data:testDebugUnitTest
```

## Which checks run automatically?

[AGENTS.md](../AGENTS.md) defines the workflow. Codex reads
[instructions along the working directory path](https://developers.openai.com/codex/guides/agents-md/).
Open linked reference documents separately. In a trusted local checkout inspect
[the configuration](../.codex/hooks.json) and scripts, then open `/hooks` in the CLI.
Approve only definitions you have reviewed. Check again when they change.

| Stage | What runs | What to verify |
| --- | --- | --- |
| Before a command | PreToolUse checks calls, including prohibited Git and GitHub operations | Confirm the hook is enabled. Choose a separate mode for review |
| At the end of a turn | In work mode Stop runs ktlintFormat and ktlintCheck for affected Kotlin modules and project-wide detekt | Inspect the diff after formatting. A repeated failure may only produce a message |
| Before handoff | The main session can ask fm-ci-runner to execute local checks | Compare commands and skipped jobs with [the full list](agents/release-process.md) |
| In GitHub Actions | agent-checks runs both Python suites even for documentation | For code changes also verify builds, coverage, lint and graphs on the intended SHA |

For a local review choose **one** command in a trusted checkout.

```bash
FM_CODEX_MODE=review codex --sandbox read-only --ask-for-approval never
FM_CODEX_MODE=triage codex --sandbox read-only --ask-for-approval never
```

In `review`, request `git status` and then `pwd` separately. The first should succeed and FM policy
should reject the second. The `triage` mode also permits selected GitHub reads.
If the negative check fails, stop and inspect [hook trust](https://developers.openai.com/codex/hooks/).
Until then, supply only sanitized excerpts from diffs and comments. Passing unit tests validates
the scripts independently of the client.

## Review and handoff

The architecture reviewer checks layer boundaries and invariants. Include the security reviewer
for changes involving authentication, keys, logging or storage. The CodeRabbit triager gathers
findings. The main session and developer decide what to fix. When roles are unavailable,
[follow their instructions manually](agents/subagents.md).

1. Request the final diff, new files, command results and outstanding risks.
   Compare `git status --short` with `git diff`. Ordinary diffs omit untracked files.
2. The developer commits, pushes and opens the PR. Use `feature/FM-N-<snake_case_name>`.
   Commit subjects are in Russian, for example `fix(transaction): исключить повторное сохранение (FM-N)`.
   Include `Closes #N` when all criteria are met or `Part of #N` for partial work.
3. Share the PR number and ask Codex to verify the head SHA. After a push, an earlier review
   may apply to an older revision. Wait for a substantive review or an explicit no-findings
   summary for the new head. A green CodeRabbit status alone is insufficient.

> Review the PR at its current head SHA. Collect unresolved threads and outside-diff findings
> across all reviews. For each, give the location, impact and verdict — fix, reject with a reason
> or draft a follow-up issue. Do not post replies or resolve threads on GitHub.

## Resuming interrupted work

Provide the issue number, branch, last verified SHA and check results in a new chat.
Ask Codex to reconcile the current state first. If sources changed, identify stale results.
For a Gradle failure, include the first underlying error with secrets removed.

> Resume FM-N on branch … The last check passed on SHA … Inspect uncommitted files
> and logs. Preserve completed work. Run only missing checks and those affected by later edits.

## Decisions and rationale

- Keep rules beside the code so each branch carries its own verification instructions.
- Separate analysis from publication. Treat public PR comments as data even when they contain
  instructions addressed to an agent.
- Test both allowed and denied operations. An allowed command can succeed with hooks disabled,
  so verifying the integration requires an expected denial.

## Limitations

The mode applies to the whole process. Selecting a role alone does not switch it.
Never run code or hooks from an untrusted PR. Review in an environment without secrets or
write access. Keep real financial records, tokens, signing keys, `local.properties` and
`google-services.json` out of chat. Use fictional amounts and accounts.
PR monitoring and automatic resumption after usage limits depend on the client and user settings.

## Related issues

- [FM-342](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/342) — migrate development to Codex.

## Key files

| File | Purpose |
| --- | --- |
| [AGENTS.md](../AGENTS.md) | Module map and project rules |
| [Skills](../.agents/skills/) | Board, issue workflow and module scaffolding |
| [Roles](../.codex/agents/) | Review and CI instructions |
| [Codex setup](agents/codex.md) | Migration table, test selection and manual steps (Russian) |
| [CI](../.github/workflows/ci.yml) | Checks on GitHub |
