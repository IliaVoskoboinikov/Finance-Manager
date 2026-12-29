# PR review rules

**English** · [Русский](copilot-instructions.ru.md)

Finance Manager is an offline-first Android app using Kotlin, Jetpack Compose, Hilt, Room,
Navigation 3 and WorkManager. Modules include `app`, `core:*`, `feature:*:api`,
`feature:*:impl` and `sync`. CodeRabbit and Copilot use these rules. See `.coderabbit.yaml`
(`path_instructions`) for area-specific requirements and `docs/agents/*.md` for detailed guides.

## Review

- Write concise comments **in Russian**. Describe the issue, impact and a concrete fix.
- Mark severity.
  - 🔴 **Blocker** — bug, data loss or corruption, leaked secrets or PII, crash or race.
  - 🟠 **Important** — architecture violation, untested logic or documentation mismatch.
  - 🟡 **Suggestion** — readability, simplification or optional improvement.
- Skip checks already covered by CI.
  - Formatting and style (ktlint).
  - Complexity, length, magic numbers and hardcoded `Dispatchers.*` (detekt).
  - Compose API rules for `modifier` on the root, `MutableState` and mutable collections,
    event names (`onClick`), private `@Preview` and Material 2 (detekt and `io.nlopez.compose.rules`).
  - `java.util.Date` and `Calendar` (lint `OldDate`, Konsist).
  - UseCase and Repository packages, `Entity` outside `core:database`, DTOs outside `..dto..`,
    `@HiltViewModel` (Konsist).
  - Module dependencies (`assertModuleGraph`, `CheckConventionsPlugin`).
  - Navigation annotations against `*/nav/*.nav` baselines (`navCheck`).
  - Coverage threshold (Kover).
- Avoid subjective renaming and public API changes without a concrete reason.

## Deliberate decisions

- Room relations are logical and resolved in code without `@ForeignKey` or `@Index`.
  The offline-first model uses separate `localId` and `serverId` and soft deletion via `PENDING_DELETE`.
- `fallbackToDestructiveMigration` was chosen before release when data could be resynced from
  the server. Check the current [database rules](../docs/agents/database.md) for migrations.
- `android.util.Log` is the project convention.
- `usesCleartextTraffic` and HTTP apply to the test backend (`http://yourflow.pro/`) only.
  FM-99 covers HTTPS before production.
- Compose UI tests are deferred and Compose UI is excluded from Kover.
- `lifecycle-viewmodel-navigation3` stays on 2.10.x because 2.11 requires `compileSdk 37`.

## Project invariants

- **Layers.** `core:domain` is pure Kotlin. Room `Entity`, DTOs, Retrofit `Response` and
  `HttpException` stay in data. UseCases own business logic. Keep it out of Composables and ViewModels.
- **Errors.** Repositories and UseCases return `DomainResult` or `Flow<DomainResult>`.
  Exceptions do not cross layers. ViewModels map results to `UiState`.
- **Data.** Room is the source of truth. Network access is for sync. Sync categories, accounts
  and transactions in that order. Resolve conflicts with last-write-wins. Use `BigDecimal` for money.
- **Coroutines.** Inject dispatchers. Avoid `GlobalScope` and `runBlocking`. Propagate
  `CancellationException`. Collect flows with `collectAsStateWithLifecycle()`.
- **Navigation.** Use a `@Serializable NavKey` from `:api`. Each feature registers only its own keys.
  Navigate with `navigator.goTo(...)`. Pass ViewModel arguments through assisted factories
  instead of `SavedStateHandle`.
- **Security.** Use `CryptoManager` (`core:security`) for encryption. Keep secrets out of code.
  Keep tokens, PINs and personal data out of logs and `ErrorLogger`. Never expose a raw PIN to presentation.

## Required changes

- Test new UseCase, ViewModel and repository logic for success, edge cases and errors.
- Add KDoc to public classes and functions and `@Preview` to new UI components.
- Increment the `@Database` version for Room schema changes.
- Update `@NavDestination`, `@NavEdge` and `@NavPreview` annotations and `*/nav/*.nav` with `./gradlew navDump`.
- Add new strings to `values/` and `values-ru/`.
- Update both module READMEs. For new modules update `settings.gradle.kts` and `docs/modules.md`.
  Document complex cross-cutting features in both languages in `docs/`.
- Use `Closes #N` for the board task and branch `feature/FM-N-…`. Keep unrelated work in separate tasks.
  Track checklists on the board.
