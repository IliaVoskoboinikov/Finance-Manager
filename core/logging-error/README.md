# `:core:logging-error`

**English** · [Русский](README.ru.md)

## Responsibility

Nonfatal error logging. `ErrorLogger` is implemented by `CrashlyticsLogger` (Firebase Crashlytics), wired through `CrashlyticsModule`. Without `FirebaseApp` (builds without `google-services.json`), errors go only to logcat.

`redacted()` copies the `cause` chain into `RedactedException` with each type and stack. Crashlytics receives no original message because libraries can include parsed values, e.g. `DateTimeParseException: Text '…' could not be parsed` or Gson `JsonReader` reporting `Expected a long but was …`. Release logcat receives the same copy. Only debug logcat includes full text (`BuildConfig.DEBUG`). The copy contains the original type, so `consumer-rules.pro` preserves `Throwable` subclass names against R8 obfuscation.

At the start of `App.onCreate`, `installFatalErrorRedaction()` wraps the JVM default uncaught exception handler in release builds. The handler receives the original thread and a sanitized copy. If redaction fails, it receives a prebuilt exception without original data. Earlier crashes, native errors and thread handlers bypassing the default handler remain outside this protection. The debug handler stays unchanged.

Strings (`message`, `recordError(String)`) pass through verbatim. Exclude PII, amounts, credentials, tokens and `throwable.message`. See [security rules](../../docs/agents/security.md).

## Module dependency graph

<!--region graph-->

```mermaid
---
config:
  layout: elk
  elk:
    nodePlacementStrategy: SIMPLE
---
graph TB
    :core:logging-error

    classDef android-library fill:#9BF6FF,stroke:#000,stroke-width:2px,color:#000;
```
