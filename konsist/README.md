# :konsist

**English** · [Русский](README.ru.md)

Architecture tests for classes and files beyond the module graph.

## Why a separate module?

| Tool | Level | Checks |
|---|---|---|
| `:app:assertModuleGraph` (`com.jraska.module.graph.assertion`) | Module graph | Graph height and forbidden edges |
| `soft.divan.check.conventions` (`CheckConventionsPlugin`) | Module | Convention plugins, no core → feature or impl → impl dependencies |
| `:konsist` | Class, file, package | Location, name, annotations and imports |

Konsist reads source files directly. The test module has no production code or app dependencies and does not increase APK size.

## Rules

[ArchitectureKonsistTest.kt](src/test/java/soft/divan/financemanager/konsist/ArchitectureKonsistTest.kt) enforces [project rules](../docs/agents).

- UseCases use `*UseCase` in `..domain..`.
- Repository interfaces live in `..domain..`, implementations named `*RepositoryImpl` in data.
- Room `@Entity` stays in `:core:database` and DTOs in `..dto..`.
- `java.util.Date` and `Calendar` are forbidden, also checked by `OldDate`.
- ViewModels use `*ViewModel` and `@HiltViewModel`.
- Scopes must be nonempty so a passing test actually checks code.

Two rules remain outside these tests pending review of existing exceptions.

- Inject `CoroutineDispatcher` instead of `Dispatchers.IO` and `Dispatchers.Default`. Seven occurrences include deliberate choices such as `AppModule` and defaults for `safeApiCall` and `safeDbCall`.
- Use one presentation package name. Both `presenter` and `precenter` exist.

## Running

```bash
./gradlew :konsist:test
```

When a rule fails, fix the bug or update the test for an intentional convention change. Do not suppress the failure.
