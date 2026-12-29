# Working with Finance Manager in Codex

**English** · [Русский](codex.ru.md)

[Developer guide](../chatgpt.md)

## First launch

1. Install Git, the local Codex CLI, Python 3.11+, JDK 21 (Temurin for CI), Android SDK platform 36 and Build Tools. Set `JAVA_HOME` and `ANDROID_HOME`. Check versions in [Const.kt](../../build-logic/convention/src/main/kotlin/Const.kt) and the [version catalog](../../gradle/libs.versions.toml). The repository includes the Gradle Wrapper.
2. Configure GitHub CLI with Projects access for the board. Check `gh auth status`. Local tests require no GitHub login. Do not copy real keys, signing settings or Firebase configuration. The build warns that Firebase is disabled without configuration.
3. Run these commands in a terminal. The first build downloads dependencies. Both Python suites run without an Android SDK.

```bash
git clone https://github.com/IliaVoskoboinikov/Finance-Manager.git
cd Finance-Manager
python3 -B -m unittest discover -s .github/scripts
python3 -B -m unittest discover -s .codex/hooks/tests
./gradlew :core:domain:test --tests '*DomainErrorTest'
./gradlew :app:assembleDebug
codex
```

Open the clone root. Inspect the [rules](../../AGENTS.md), [.codex/hooks.json](../../.codex/hooks.json) and invoked scripts before trusting the project. In the CLI, open `/hooks`, check the source and allow PreToolUse and Stop. Recheck definitions after changes. Passing Python tests does not establish that the client enabled hooks. In a separate review session, verify that FM policy rejects a harmless `pwd` request and allows `git status`. Stop tool-assisted review if the hook is skipped. See [hook documentation](https://developers.openai.com/codex/hooks/).

## Workflows

- `$fm-task FM-N` — read the card, check the digest and follow [fm-task](../../.agents/skills/fm-task/SKILL.md). For practice, explicitly request a walkthrough without board changes. For regular work, [board](../../.agents/skills/board/SKILL.md) uses [board.py](../../.github/scripts/board.py). Put `--dry-run` before the command.
- `$new-module` — specify the type and name. In a separate copy, create `:core:sample`, wire it into app and add a function with a boundary test. Run `./gradlew :core:sample:check :app:assertModuleGraph`. Inspect the diff and keep the sample out of the working branch. For real modules, follow the [full workflow](../../.agents/skills/new-module/SKILL.md), including Aalekh.
- To rehearse PR review, give the [reviewer](subagents.md) a local diff and a synthetic comment. Test a SHA mismatch and do not send replies. If skills are missing, open each SKILL.md manually. Extra global plugins are optional.

## Selecting checks

| Change | Start with | Also check |
| --- | --- | --- |
| Use case or contract | `:core:domain:test` with `--tests` | DomainResult branches and data implementation |
| DAO, repository, sync | `:core:database:testDebugUnitTest`, `:core:data:testDebugUnitTest`, `:sync:testDebugUnitTest` | Migration, transaction, outbox, retries and user switching |
| Screen such as account | `:feature:account:impl:testDebugUnitTest` and `:feature:account:impl:check` | States, repeated taps, navigation, `navCheck` and previews |
| New dependency | `:app:assertModuleGraph`, `aalekhCheck`, `:app:dependencyGuard` | Compare classpath and metrics before changing baselines |
| Build, lint or architecture rule | `:build-logic:convention:test`, `:lint:test` or `:konsist:test` | Positive and negative cases |
| Board, rules and automation | Both unittest commands above | Fresh clone, working links, restrictions and manual workflow |

Pass task names to `./gradlew` from the root. Run the [mandatory checks](release-process.md) before reporting. For local release builds use [disposable signing](../commands.md) and disable Crashlytics mapping upload.

## Migration table

| Previous source | Current rule | Verification and manual steps |
| --- | --- | --- |
| CLAUDE.md, AGENTS.md and automatic imports | [AGENTS.md](../../AGENTS.md), [area rules](../README.md) | Name the module, dependencies, test and data boundary in a new session. Open links explicitly |
| Git, interview, language, KDoc, README and decisions | AGENTS.md, [board](task-board.md), [process](release-process.md) | Check the plan and diff manually. The owner handles commits, push, PR and merge |
| Three .claude/skills workflows | [.agents/skills](../../.agents/skills/) | Rehearsals above, board and ci_failure tests. Status changes need Projects access |
| Four .claude/agents roles | [TOML and invocation order](subagents.md) | Check roles, manually replace missing tools and verify head SHA |
| settings.json, Bash deny and deny-git | [PreToolUse](../../.codex/hooks/deny-git.py) | Test direct and nested commit, push, reset, rebase, gh pr create and merge |
| Secret file restrictions | AGENTS.md and explicit Bash filename checks | Use an isolated clone without secrets. Hard enforcement needs filesystem restrictions. Aliases, dynamic paths and other tools remain outside this check |
| Reviewer shell and GitHub restrictions | [review](../../.codex/hooks/review-bash-allowlist.py), [triage](../../.codex/hooks/triager-gh-readonly.py), [shared parser](../../.codex/hooks/agent_shell.py) | Test permitted reads and denials, including substitutions and GraphQL. Select the mode manually |
| Stop and change checks | [verify-changes.py](../../.codex/hooks/verify-changes.py) | Work mode formats affected Kotlin modules and checks ktlint and detekt. A temporary Gradle test checks initial denial and retry. Run checks for build-logic and root scripts manually |
| Hooks and board tests | [agent-checks](../../.github/workflows/ci.yml) | unittest on master pushes, PRs and release CI calls. Local hooks cannot replace CI |
| Old PR linking and Auto-fix | [Post-PR procedure](release-process.md) | Verify linking and current SHA manually when unsupported. Do not promise background monitoring or publish without authorization |

Local restrictions help prevent mistakes. Use a separate environment without credentials for untrusted code. If hooks are unavailable, run checks manually in a trusted clone.
