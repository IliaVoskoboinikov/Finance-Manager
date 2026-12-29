# Безопасность

[English](security.md) · **Русский**

## Секреты

- Никогда не записывай секреты, ключи API или токены в исходный код.
- `API_TOKEN` и `YANDEX_CLIENT_ID` читаются из окружения, для локальной разработки запасной источник — `local.properties`. Данные Keystore (`KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) только из окружения.
- Для релизов используй секреты CI/CD. `release.jks` и `google-services.json` исключены из Git.
- В GitHub Actions передавай `${{ … }}` через `env:` и используй `"$VAR"` вместо прямой подстановки в `run:`. Иначе сообщения коммитов, имена веток и задач могут выполниться как команды. Передавай текст в multipart `curl` через `--form-string`. `-F` воспринимает значения с `@` или `<` как файлы. См. `.github/actions/send-file-tg`.

## Защита данных

- Шифруй чувствительные значения через `CryptoManager` (`core:security`), AES/GCM и Android KeyStore. Не используй устаревшие `androidx.security.crypto`, `EncryptedSharedPreferences` и `MasterKey`.
- JWT шифруются через `CryptoManager` и хранятся в DataStore (`core:auth`).
- PIN хешируется через PBKDF2 с солью (`PinHasher`), затем хеш шифруется через `CryptoManager` и сохраняется в SharedPreferences (`feature:security`).
- База всегда использует SQLCipher. Ключ DEK оборачивается по уровню защиты (`DekEnvelope` в `core:security`) и хранится в DataStore внутри `noBackupFilesDir`. См. [шифрование](../encryption.ru.md).
- Не храни секреты и персональные данные открыто. Не передавай секрет или PIN в presentation. Предоставляй только проверку `verify(...)`.

## Ключ базы

- На уровне PIN снаружи Keystore, внутри PIN. `AES-GCM(Keystore, AES-GCM(PIN key, DEK))`. Обратный порядок позволяет перебирать PIN офлайн.
- Не пересоздавай молча отсутствующий или инвалидированный ключ Keystore для базы. Это приведёт к потере данных. Передавай `KeyUnavailableException` → `LocalDataState.KeyLost`. Для базы используй `KeystoreKeys`, поскольку `AndroidCryptoManager` пересоздаёт ключи при ошибках.
- Меняй набор ключей через `VaultCore`. Собери, проверь через `verify` (тот же DEK), запиши атомарно и удали неиспользуемые псевдонимы Keystore. Для каждой обёртки используй новый псевдоним.
- Храни байты ключа в `ByteArray` или `CharArray`, никогда в `String`. После использования обнуляй через `fill(0)`. DEK и биометрическая сессия `Cipher` остаются вне presentation.
- Учитывай попытки PIN до проверки (`PinAttemptPolicy`). Десятая ошибка стирает данные и завершает сеанс. Выход и стирание выполняй вне блокировки `VaultCore`, так как выход сам вызывает стирание.
- Паузы измеряй через `MonotonicClock` (`elapsedRealtime`). Пользователь может перевести системные часы вперёд. `Clock` нужен только для преобразования остатка в `Instant` для UI.
- Биометрия открывает DEK только через `BiometricPrompt.CryptoObject` с `BIOMETRIC_STRONG`. При потере или инвалидации ключа удаляется биометрическая копия, PIN и данные сохраняются. При `KeystoreUnreadableException` копия сохраняется до повторной попытки.

## Экран и резервные копии

- `FLAG_SECURE` включён по умолчанию. `MainActivity` устанавливает его до первого кадра и снимает только после чтения настройки.
- `data_extraction_rules.xml` и `backup_rules.xml` исключают все данные из облачных копий и переноса между устройствами. На Android 12+ `allowBackup="false"` не отключает перенос.
- Кеш ответов OkHttp выключен. Ответы API не должны попадать в `cacheDir` открытым текстом.

## Транспорт

- Для production обязателен HTTPS. Не выпускай `usesCleartextTraffic="true"`.
- До релиза `BuildConfig.HOST` указывает на тестовый `http://yourflow.pro/` в `debug` и `release` (`core/network/build.gradle.kts`). В `app/src/main/AndroidManifest.xml` настроено `usesCleartextTraffic="true"` только для этого стенда. Переход на HTTPS до production — FM-99. Не добавляй новые HTTP-адреса.

## Логирование

- Используй `android.util.Log`.
- `LoggingInterceptor` пишет тела на уровне `BODY` только в debug. В release используется `NONE`, тела запросов и ответов и заголовки `Authorization` не попадают в логи.
- Исключи персональные данные, учётные данные и токены из логов и сообщений `ErrorLogger` (Crashlytics).
- Текст исключения может содержать значения из библиотек, например `DateTimeParseException: Text '<value>' could not be parsed` и `Expected a long but was <value>` из Gson `JsonReader`. `CrashlyticsLogger` отправляет только тип и стек каждой причины (`redacted()`). В release logcat получает ту же копию. Полный текст доступен только в debug logcat.
- Строки `ErrorLogger` передаются как есть. Не используй `throwable.message` и текст сервера. Используй `javaClass.simpleName`, идентификаторы и коды. Это относится и к `reason` из `OutboxCallOutcome`. В release `App.onCreate` устанавливает `installFatalErrorRedaction()` для очистки JVM-исключений перед передачей прежнему обработчику. Ранние сбои, нативные ошибки и отдельные обработчики потоков этим не покрываются.
- Для сумм используй `BigDecimalTypeAdapter` (`core:network`). Некорректная сумма даёт `JsonSyntaxException("Malformed decimal at <json path>")` без значения и причины `NumberFormatException`. На Android 8–11 (Harmony `java.math`) `BigDecimal(String)` выводит число в `For input string: "…"`. Адаптер Gson пишет `Failed parsing '<amount>'`. Не заменяй текущий адаптер на эти варианты.
