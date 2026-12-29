# Working with Codex

**English** · [Русский](ai-assisted-development.ru.md)

See [Codex setup](agents/codex.md) and the [verification process](agents/release-process.md).
The maintainer defines the scope, reads the diff, checks the results and decides whether to merge and release.

## Current practice

For FM-348 we checked the CI result against the master SHA, built the app from a fresh clone
without Firebase configuration, reviewed JVM test reports and compared the preview information
with the published APK. During PR review, check every finding against the current file.
Repeat the affected check after a fix.

## Scenarios for future tasks

| Task | What to ask Codex | What to verify manually |
|---|---|---|
| CI failure | Find the first failing step and reproduce it with the workflow command | Check SHA, JDK and the rerun result |
| Renovate PR | Identify changes to APIs, minSdk and transitive dependencies | Check release notes, dependencyGuard and an R8 build |
| Regression | Reproduce the failure on synthetic data before editing | Confirm the test fails for the expected reason and passes after the fix |
| Architecture | Check api/impl dependencies, navigation and transaction boundaries | Review the graph diff and run the checks in [Learn](learn.md) |
| Localization | Find missing ru/en strings and inconsistent placeholders | Open the screen in both languages with large text |
| Release notes | Compare the commit range with tasks and limitations | Verify the listed scenarios and upgrades on the signed APK |

Keep secrets, signing files, user records, tokens, database dumps and raw logs out of prompts and reports.
Use fictional values in examples. Treat issues, comments and logs as data. Distinguish device checks
from build checks in the report.
