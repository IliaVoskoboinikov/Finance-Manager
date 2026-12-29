# `:core:logging-error`

[English](README.md) · **Русский**

## Назначение

Логирование нефатальных ошибок: интерфейс `ErrorLogger` и его реализация
`CrashlyticsLogger` (Firebase Crashlytics, подключается через `CrashlyticsModule`).
Если `FirebaseApp` не поднят (сборка без `google-services.json`), ошибки пишутся только в logcat.

Исключение уходит в Crashlytics без текста: `redacted()` копирует цепочку `cause` в
`RedactedException` с типом и стеком каждого звена. Текст пишут библиотеки, и в него попадают
разбираемые значения (`DateTimeParseException: Text '…' could not be parsed`, Gson `JsonReader`:
`Expected a long but was …`). В logcat release-сборки — та же копия, полный текст — только в
debug (`BuildConfig.DEBUG`). Исходный тип — в тексте копии; чтобы R8 его не обфусцировал,
`consumer-rules.pro` сохраняет имена наследников `Throwable`.

В начале `App.onCreate` функция `installFatalErrorRedaction()` в release оборачивает
текущий обработчик необработанных исключений JVM. Он получает исходный поток и очищенную
копию ошибки. При сбое очистки передаётся заранее созданная ошибка без исходных данных.
Защита не распространяется на сбои до установки, нативные ошибки и обработчики потоков,
которые обходят обработчик по умолчанию. В debug обработчик не меняется.

Строки (`message`, `recordError(String)`) уходят как есть, поэтому в них нельзя передавать PII,
суммы, credentials, токены и `throwable.message` (см. `docs/agents/security.md`).

## Граф зависимостей модуля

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
