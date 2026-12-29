# `:core:network`

**English** · [Русский](README.ru.md)

## Responsibility

Application networking.

The OkHttp API cache is disabled. Responses containing amounts would otherwise be stored in plaintext in `cacheDir`. The encrypted database already holds the data. `LegacyHttpCache` deletes the old cache directory on startup.

`BigDecimalTypeAdapter` parses amounts directly into `BigDecimal` without `Double`. Invalid input produces `JsonSyntaxException` with the field path and no value. On Android 8–11 `BigDecimal(String)` includes the full number in its error message, which could reach logs.

## API_TOKEN configuration

In a regular build, `project.getSecret("API_TOKEN")` checks the environment variable
first and falls back to local `local.properties` when it is unset.
With `-PofflineDemo=true`, debug and beta builds skip both sources and set
`BuildConfig.API_TOKEN` to an empty string. The [demo app](../../app/README.MD#offline-demo)
has no `INTERNET` permission.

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
    :core:network --> :core:auth
    classDef android-library fill: #9BF6FF, stroke: #000, stroke-width: 2px, color: #000;
```
