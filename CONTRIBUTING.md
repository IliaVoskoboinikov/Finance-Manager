# Contributing to Finance Manager

**English** · [Русский](CONTRIBUTING.ru.md)

Thanks for your interest! Finance Manager is a one-maintainer pet project, so the process is light,
but every change goes through the same CI gates as the maintainer's own work.

- **Questions and ideas** → [Discussions](https://github.com/IliaVoskoboinikov/Finance-Manager/discussions).
- **Bugs and feature requests** → [issues](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/new/choose)
  (use a template).
- **Security problems** → never in public, see [SECURITY.md](SECURITY.md).

By participating you agree to follow the [Code of Conduct](CODE_OF_CONDUCT.md).

## Language

Update [English documentation](docs/README.md) and its Russian translation together. Use Russian for issues, KDoc and commit messages. English issues and pull requests are welcome too.

## From fork to first review

Check the [starter tasks](docs/first-issues.md) and ask [@IliaVoskoboinikov](https://github.com/IliaVoskoboinikov) on the issue whether the scope is still available. Questions in English or Russian are welcome in Discussions. Fork the repository, then replace YOUR_LOGIN and the example task.

```bash
git clone https://github.com/YOUR_LOGIN/Finance-Manager.git
cd Finance-Manager
git remote add upstream https://github.com/IliaVoskoboinikov/Finance-Manager.git
git fetch upstream master
git switch -c feature/FM-92-sdk_names upstream/master
./gradlew :app:assembleDebug
```

Install SDK platform 36 before building. Try guest mode on an API 26+ emulator. Use fictional data. Keep signing keys, personal records and local configuration out of the diff. After running the relevant checks below, stage only your changes, review `git diff --cached`, commit and run `git push -u origin HEAD`.

Open a PR against upstream `master`. Include steps to reproduce the original problem, tests run and any gaps. For UI changes attach before/after screenshots with synthetic data. Fork workflows may need maintainer approval. Push fixes to the same branch and explain any recommendations you disagree with. The maintainer reviews the result and decides when to merge.

## Build

Requirements: JDK 21 and a recent stable Android Studio (or the Android SDK with `ANDROID_HOME` set).

```bash
git clone https://github.com/IliaVoskoboinikov/Finance-Manager.git
cd Finance-Manager
./gradlew :app:installDebug
```

No secrets are needed for a debug build. Optional values go to `local.properties` (gitignored):

| Key / file | Without it |
|------------|------------|
| `app/google-services.json` | no Crashlytics and no push notifications (the build prints a warning) |
| `YANDEX_CLIENT_ID` | Yandex ID sign-in does not work; guest mode works |
| `API_TOKEN` | not used by the app at the moment |

More commands (tests, coverage, reports, ADB recipes): [docs/commands.md](docs/commands.md).

## Before you open a pull request

1. Pick an issue from the [task board](https://github.com/users/IliaVoskoboinikov/projects/5) or open
   one first for anything bigger than a small fix, so we agree on the approach.
2. Branch name: `feature/FM-<issue number>-<snake_case_name>`, e.g. `feature/FM-42-fix_navigation`.
3. Commit messages and the PR title follow [Conventional Commits](https://www.conventionalcommits.org/):
   `type(scope): description (FM-42)`, at most 72 characters.
4. Use `Closes #42` for a complete fix or `Part of #42` for partial work. For a fork, check the description manually after opening the PR. The board workflow skips fork PRs. For branches in the main repository, check again after automation runs and remove any unintended closing keyword.
5. Run the checks CI will run on your change:

   ```bash
   ./gradlew assembleDebug testDebugUnitTest :core:domain:test :konsist:test :lint:test
   ./gradlew ktlintCheck detekt lint
   ./gradlew :koverVerifyFull                # line coverage of testable code ≥ 70%
   ./gradlew :app:dependencyGuard :app:assertModuleGraph aalekhCheck navCheck
   ```

   The full list of blocking jobs and what each one checks: [docs/ci-cd.md](docs/ci-cd.md).

## Project rules in short

The architecture is enforced by tooling, so most rules fail the build rather than the review:

- `feature:*:impl` depends only on its own `:api`, `core:*` and other features' `:api` — never on another
  `:impl` (`assertModuleGraph`, Aalekh).
- The domain layer (`core:domain`) is pure Kotlin and returns `DomainResult`, it never throws across
  layers ([docs/domain-result.md](docs/domain-result.md)).
- Room is the single source of truth; DTOs and entities never leave the data layer (Konsist).
- New screens and transitions are annotated for the navigation map (`@NavDestination`, `@NavEdge`,
  `@NavPreview`) and `./gradlew navDump` re-records the baselines ([docs/nav-graph.md](docs/nav-graph.md)).
- New non-UI logic ships with unit tests; new UI components get a `@Preview`.
- Library versions live only in `gradle/libs.versions.toml`; a new dependency means
  `./gradlew :app:dependencyGuardBaseline` and a reviewed diff.

The complete, area-by-area rule set is in [`docs/agents/`](docs/agents/) — it is written for AI coding
agents, but it is the most precise description of the conventions for humans too.

## License

By contributing, you agree that your contributions are licensed under the [Apache License 2.0](LICENSE).
