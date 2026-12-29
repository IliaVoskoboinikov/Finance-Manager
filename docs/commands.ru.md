# 🛠 Полезные команды

[English](commands.md) · **Русский**

Шпаргалка по проекту **Finance Manager**: сборка, проверки, отчёты, графы и отладка на
устройстве. Все команды запускаются **из корня репозитория** и проверены на этом проекте.
Версии инструментов — в [`gradle/libs.versions.toml`](../gradle/libs.versions.toml) и
[`gradle-wrapper.properties`](../gradle/wrapper/gradle-wrapper.properties).

> Подробности по каждой теме — в [`docs/`](README.ru.md); ссылки указаны в конце разделов.
> Задачи и известные проблемы — на [доске задач](https://github.com/users/IliaVoskoboinikov/projects/5).

## Содержание

- [Окружение и первый запуск](#окружение-и-первый-запуск)
- [Сборка и установка](#сборка-и-установка)
- [Тесты и покрытие](#тесты-и-покрытие)
- [Стиль и статический анализ](#стиль-и-статический-анализ)
- [Архитектура и граф модулей](#архитектура-и-граф-модулей)
- [Карта навигации (nav-graph)](#карта-навигации-nav-graph)
- [Размер приложения и время сборки](#размер-приложения-и-время-сборки)
- [Полный прогон «как в CI»](#полный-прогон-как-в-ci)
- [CI/CD: чем запускается какой пайплайн](#cicd-чем-запускается-какой-пайплайн)
- [Gradle: флаги и диагностика](#gradle-флаги-и-диагностика)
- [Если что-то сломалось](#если-что-то-сломалось)
- [Эмулятор](#эмулятор)
- [ADB: отладка на устройстве](#adb-отладка-на-устройстве)
- [База данных](#база-данных)
- [Где лежат отчёты](#где-лежат-отчёты)

---

## Окружение и первый запуск

### `local.properties`

Файл не коммитится. Минимальный набор ключей:

| Ключ | Зачем |
|------|-------|
| `sdk.dir` | путь к Android SDK (проставляет Android Studio) |
| `API_TOKEN` | токен бэкенда → `BuildConfig.API_TOKEN` в `:core:network` |
| `YANDEX_CLIENT_ID` | client_id Яндекс OAuth → `manifestPlaceholders` в `:app` |

Те же значения читаются из переменных окружения — так работает CI
(`getSecret()` в `app/build.gradle.kts` и `core/network/build.gradle.kts`:
сначала `System.getenv`, потом `local.properties`).

### `app/google-services.json`

**Необязателен.** Без него плагин `com.google.gms.google-services` пишет предупреждение
(`missingGoogleServicesStrategy = WARN` в `AndroidAppFirebaseConventionPlugin`), а приложение
работает без Firebase: нет Crashlytics и пушей. В git не хранится (`.gitignore`), в CI
создаётся из секрета `GOOGLE_SERVICES_JSON` (base64) экшеном
[`create-google-services`](../.github/actions/create-google-services/action.yml); без секрета
шаг пропускается, а в релизной сборке (`cd_release.yml`) падает:

```bash
echo "$GOOGLE_SERVICES_JSON" | base64 --decode > app/google-services.json
```

### JDK

| Где | JDK |
|-----|-----|
| Локально | **21** — Gradle-демон уже на нём (`./gradlew --version` → `Launcher JVM: 21`) |
| CI | **21** (Temurin, [`init-gradle`](../.github/actions/init-gradle/action.yaml)) — во всех Gradle-джобах |
| Рендер превью `navgraph` (Layoutlib) | **только 21** — на 17 падает `UnsupportedClassVersionError` и все превью выходят «no preview» |

```bash
./gradlew --version        # какая JVM реально используется Gradle
./gradlew javaToolchains   # какие JDK видит Gradle
./gradlew --stop           # прибить демонов (после смены JDK — обязательно)
```

### Первая сборка

```bash
./gradlew :app:installDebug
```

---

## Сборка и установка

| Команда | Что делает |
|---------|-----------|
| `./gradlew :app:assembleDebug` | debug-APK → `app/build/outputs/apk/debug/app-debug.apk` |
| `./gradlew :app:installDebug` | собрать и поставить на подключённое устройство/эмулятор |
| `./gradlew :app:uninstallDebug` | снести debug-сборку |
| `./gradlew :app:assembleRelease` | release-APK: R8 + shrink ресурсов + подпись (см. ниже) |
| `./gradlew :app:bundleRelease` | AAB для Google Play |
| `./gradlew :app:signingReport` | SHA-1 / SHA-256 отпечатки (нужны для Firebase и Яндекс OAuth) |
| `./gradlew -q :app:printVersionName` | печатает `Const.VERSION_NAME`; ⚠️ не знает про `-PversionName` (см. [FM-75](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/75)) |
| `./gradlew clean` | снести `build/` |

### applicationId по типам сборки

| Build type | applicationId |
|------------|---------------|
| `debug` | `soft.divan.financemanager.debug` (`applicationIdSuffix = ".debug"`) |
| `release` | `soft.divan.financemanager` |

Это важно для всех `adb`-команд ниже — на устройстве debug и release живут рядом.

### Релизная сборка локально

Версия задаётся проектными свойствами (иначе берётся `Const.VERSION_CODE` / `Const.VERSION_NAME`),
пароли подписи — переменными окружения:

```bash
KEYSTORE_PASSWORD=… KEY_ALIAS=… KEY_PASSWORD=… \
./gradlew :app:assembleRelease -PversionName=0.1.0 -PversionCode=1000
```

Keystore берётся из **`app/release.jks`** (`./gradlew :app:signingReport` покажет, куда именно
смотрит конфиг). Файл `release.jks` в корне репозитория сборкой **не используется** — его надо
положить в `app/`; в CI туда его кладёт CD-workflow из секрета `JKS_KS`.

Для локальной проверки R8 создай одноразовый ключ вне проекта. Подписанный им APK
не предназначен для публикации. Исключи uploadCrashlyticsMappingFileRelease, чтобы
не загружать mapping в Firebase. Запускай блок целиком в Bash.

```bash
(
  set -e
  signing_dir=$(mktemp -d)
  trap 'rm -f "$signing_dir/test.p12"; rmdir "$signing_dir"' EXIT
  keytool -genkeypair -keystore "$signing_dir/test.p12" -storetype PKCS12 \
    -storepass android -keypass android -alias androiddebugkey -keyalg RSA \
    -keysize 2048 -validity 2 -dname "CN=Local Test"
  ./gradlew :app:assembleRelease -x :app:uploadCrashlyticsMappingFileRelease \
    -Pandroid.injected.signing.store.file="$signing_dir/test.p12" \
    -Pandroid.injected.signing.store.password=android \
    -Pandroid.injected.signing.key.alias=androiddebugkey \
    -Pandroid.injected.signing.key.password=android
)
```

Если `:app:minifyReleaseWithR8` падает на `Missing class …`, R8 сам пишет нужные правила в
`app/build/outputs/mapping/release/missing_rules.txt`. Их переносят в `app/proguard-rules.pro`
с комментарием, почему класса нет (пример — `-dontwarn kotlinx.parcelize.Parcelize` для Yandex
ID SDK), и проверяют сценарий на release-сборке. В CI release собирает джоба `build-release` на
каждом PR с изменениями кода (правки только `*.md` / `docs/**` её пропускают), а при падении
выкладывает этот файл артефактом `r8-missing-rules` — см.
[docs/ci-cd.md](ci-cd.ru.md#как-устроены-отдельные-джобы).

В CD версия вычисляется из имени ветки `releases/**v.X.Y.Z`
(`VERSION_CODE = MAJOR*1000000 + MINOR*1000 + PATCH`) — см. [docs/ci-cd.md](ci-cd.ru.md).

---

## Тесты и покрытие

| Команда | Что делает |
|---------|-----------|
| `./gradlew testDebugUnitTest` | все юнит-тесты Android-модулей (JVM + Robolectric) |
| `./gradlew :core:domain:test :konsist:test :lint:test` | чистые JVM-модули — у них задача называется просто `test` |
| `./gradlew :build-logic:convention:test` | тесты конвеншен-плагинов (included build, в Kover не попадает) |
| `./gradlew :feature:<name>:impl:check` | полный набор проверок одного модуля (тесты + ktlint + lint) |

Точечный запуск:

```bash
# Android-модуль
./gradlew :feature:transaction:impl:testDebugUnitTest --tests "*TransactionViewModel*"

# JVM-модуль (:core:domain, :lint)
./gradlew :core:domain:test --tests "*GetTransactionsByPeriodUseCase*"
```

Инструментальные тесты SQLCipher, Android Keystore и хранилища запускаются на эмуляторе. См. [device-tests.yml](../.github/workflows/device-tests.yml) и [проверку демоверсии](../app/README.ru.md#демо-без-сети).

```bash
./gradlew :core:database:connectedDebugAndroidTest :core:security:connectedDebugAndroidTest :core:data:connectedDebugAndroidTest
```

### Покрытие (Kover)

⚠️ **Важно: ведущее двоеточие.** `:koverVerifyFull` — задача **корневого** проекта, она считает
агрегированный отчёт и проверяет порог. Без двоеточия Gradle запустит одноимённую задачу
**в каждом модуле**: посчитает по-модульные проценты, а гейт не сработает вовсе (правила
`verify` заданы только в корневом `build.gradle.kts`). CI использует форму с двоеточием.

| Команда | Что делает |
|---------|-----------|
| `./gradlew :koverLogFull` | одна строка `application line coverage: NN%` по всему проекту |
| `./gradlew :koverHtmlReportFull` | HTML-отчёт → `build/reports/kover/htmlFull/index.html` |
| `./gradlew :koverXmlReportFull` | XML-отчёт → `build/reports/kover/reportFull.xml` |
| `./gradlew :koverVerifyFull` | гейт: падает, если ниже порога `minBound` |

Порог и список исключений (сгенерированный код, `@Composable`, `*Activity`, `*FeatureImpl`)
живут в корневом [`build.gradle.kts`](../build.gradle.kts) — единственный источник истины.

📖 [docs/testing.md](testing.ru.md)

---

## Стиль и статический анализ

| Команда | Что делает |
|---------|-----------|
| `./gradlew --continue ktlintCheck` | проверка форматирования всех модулей |
| `./gradlew --continue ktlintFormat` | автоформатирование |
| `./gradlew ktlintGenerateBaseline` | baseline ktlint |
| `./gradlew detekt` | статический анализ; одна агрегированная задача на весь проект |
| `./gradlew detektBaseline` | снять baseline detekt (чтобы он применялся, путь надо прописать в `detekt { baseline = … }`) |
| `./gradlew lint` | Android Lint + кастомные правила модуля `:lint` (например `OldDate`) |
| `./gradlew :app:lintDebug` | lint по одному варианту одного модуля (быстрее) |
| `./gradlew lintFix` | применить безопасные автофиксы |
| `./gradlew updateLintBaseline` | обновить baseline Android Lint |

Конфиги: [`config/detekt/detekt.yml`](../config/detekt/detekt.yml), ktlint настраивается в
блоке `subprojects { … }` корневого `build.gradle.kts`.

📖 [docs/agents/coding-style.md](agents/coding-style.ru.md)

---

## Архитектура и граф модулей

| Команда | Что делает |
|---------|-----------|
| *(любой запуск Gradle)* | `CheckConventionsPlugin` — **реальная** проверка архитектуры: core ↛ feature, api ↛ impl, impl ↛ impl, применение конвеншен-плагинов |
| `./gradlew :app:assertModuleGraph` | проверяет граф модулей по правилам `ModuleGraphConventionPlugin`: высота не больше 6 рёбер, запрещённые рёбра (`:core:domain` → data-слой, `core`/`feature`/`:sync` → `:app`, `:sync` и `core` → `feature`, `:api` → `:impl`) |
| `./gradlew :app:generateModulesGraphStatistics` | статистика графа: число модулей, рёбер, высота, самый длинный путь |
| `./gradlew :app:generateModulesGraphvizText -Pmodules.graph.output.gv=docs/graphs/modules_prodget/all_modules` | DOT-описание графа модулей |
| `./gradlew projects` | дерево всех модулей проекта |

Отрисовать DOT в PNG (нужен graphviz: `brew install graphviz`):

```bash
dot -Tpng docs/graphs/modules_prodget/all_modules -o docs/graphs/modules_prodget/all_modules.png
```

Зависимости модуля:

```bash
./gradlew :feature:transaction:impl:dependencies --configuration debugRuntimeClasspath
./gradlew :app:dependencyInsight --configuration debugRuntimeClasspath --dependency retrofit
```

Отчёт AGP о «лишних/недостающих» зависимостях (эвристика — к советам относиться критично,
он, например, предлагает выкинуть BOM'ы):

```bash
./gradlew :app:analyzeDebugDependencies
cat app/build/intermediates/analyze_dependencies_report/debug/analyzeDebugDependencies/analyzeDependencies/dependenciesReport.json
```

📖 [docs/modularization.md](modularization.ru.md), [docs/modules.md](modules.ru.md)

---

## Архитектура: Aalekh

Плагин **Aalekh** реально проверяет архитектуру графа модулей (слои, изоляция фич,
reachability, циклы, метрики) — то, что `assertModuleGraph` сейчас не делает. Применяется в
[`settings.gradle.kts`](../settings.gradle.kts), настраивается блоком `aalekh { }` в корневом
[`build.gradle.kts`](../build.gradle.kts). Все задачи — в группе `aalekh`.

| Команда | Что делает |
|---------|-----------|
| `./gradlew aalekhReport` | интерактивный HTML-отчёт → `build/reports/aalekh/index.html` (+ `aalekh-metrics.csv`) |
| `./gradlew aalekhCheck` | ⚠️ проверка правил; падает на ERROR-нарушениях. Висит на `check`, блокирует CI |
| `./gradlew aalekhExtract` | граф модулей в JSON → `build/tmp/aalekh/graph.json` |
| `./gradlew aalekhBaseline` | заморозить текущие нарушения → `config/aalekh/aalekh-baseline.json` (коммитим) |
| `./gradlew aalekhSnapshot` | слепок архитектуры → `config/aalekh/aalekh-snapshot.json` (коммитим; нужен для `aalekhDiff`) |
| `./gradlew aalekhDiff` | что изменилось в архитектуре vs снапшот → `aalekh-diff.md` (коммент в PR) |
| `./gradlew aalekhMermaid` | диаграмма графа → `aalekh-graph.mmd` / `.md` / `.dot` |
| `./gradlew aalekhDocs` | Markdown-документация архитектуры → `build/reports/aalekh/docs/` |
| `./gradlew aalekhMainSequence` | abstractness/instability/distance per module → `aalekh-main-sequence.md` / `.json` |
| `./gradlew aalekhTemporal` | change-coupling и hotspots из git-истории → `aalekh-temporal.md` / `.json` |
| `./gradlew aalekhAffected` | модули, задетые диффом, и их blast radius → `aalekh-affected.md` / `.json` |
| `./gradlew aalekhMetrics` | значения кастомных `MetricProvider` → `aalekh-custom-metrics.md` / `.json` |

Отчёт открывается вручную (в CI-конфиге автооткрытие браузера выключено):

```bash
open build/reports/aalekh/index.html
```

Типовой цикл при осознанном изменении графа (новый модуль/ребро): внести правку →
`./gradlew aalekhCheck` (если правило поймало новое нарушение — починить или, если оно
принято, пересобрать baseline) → при изменении структуры обновить снапшот и закоммиченный отчёт:

```bash
./gradlew aalekhBaseline aalekhSnapshot       # обновить заморозку и снапшот
./gradlew aalekhReport aalekhMermaid          # перегенерировать отчёт и диаграмму
cp build/reports/aalekh/index.html    docs/graphs/aalekh/index.html
python3 .github/scripts/update_aalekh_graph.py
# закоммитить: config/aalekh/*.json, docs/graphs/aalekh/**
```

Закоммиченная копия отчёта — [`docs/graphs/aalekh/index.html`](graphs/aalekh/index.html),
диаграмма графа — [`docs/graphs/aalekh/graph.md`](graphs/aalekh/graph.ru.md).

📖 [docs/aalekh.md](aalekh.ru.md)

---

## Карта навигации (nav-graph)

Граф экранов собирается из аннотаций `@NavDestination` / `@NavEdge` / `@NavPreview`
плагином `compose-nav-graph`.

| Команда | Что делает |
|---------|-----------|
| `./gradlew navCheck` | ⚠️ обязательна после правки навигации: падает, если граф разошёлся с `*/nav/*.nav` (в CI — джоба `nav-graph`) |
| `./gradlew navDump` | перезаписать `.nav`-бейзлайны (коммитим вместе с изменением графа) |
| `./gradlew :app:aggregateNavGraph` | склеить графы всех модулей → `app/build/navgraph-aggregated/nav-graph.json` |
| `./gradlew :app:exportNavGraphHtml` | интерактивный HTML-граф → `app/build/navgraph/` |
| `./gradlew :app:exportNavGraphImage` | PNG-граф → `app/build/navgraph/` |
| `./gradlew :app:exportPreviewGalleryHtml` | галерея всех `@Preview` (HTML) → `app/build/navgallery/` |
| `./gradlew :app:exportPreviewGalleryImage` | галерея всех `@Preview` (PNG) → `app/build/navgallery/` |
| **`./gradlew :app:exportNavGraphToDocs`** | **экспорт графа и галереи сразу в `docs/graphs/nav_graph/`** — эту папку коммитим |

Рендер миниатюр требует **JDK 21**. Если Gradle-JVM у вас 17 — задайте её точечно:

```bash
JAVA_HOME=$(/usr/libexec/java_home -v 21) ./gradlew :app:exportNavGraphToDocs
```

Типовой цикл после добавления экрана: разметить аннотациями → `./gradlew navDump` →
закоммитить `.nav` → при желании `:app:exportNavGraphToDocs`.

📖 [docs/nav-graph.md](nav-graph.ru.md), [docs/navigation3.md](navigation3.ru.md)

---

## Размер приложения и время сборки

| Команда | Что делает |
|---------|-----------|
| `./gradlew :app:analyzeDebugBundle --no-configuration-cache` | отчёт Ruler → `app/build/reports/ruler/debug/report.html` (+ `report.json`) |
| `./gradlew :app:assembleDebug` | побочно пишет тайминги задач → `app/build/reports/buildTimeTracker/build.csv` |
| `./gradlew :app:assembleDebug --profile` | HTML-профиль сборки → `build/reports/profile/` |

> ⚠️ Ruler **несовместим с configuration cache** (он включён в `gradle.properties`), поэтому без
> `--no-configuration-cache` задача падает с
> `error writing value of type 'kotlin.SynchronizedLazyImpl'`. В CI это работает потому, что там
> Gradle всегда запускается с `--no-configuration-cache`.

---

## Полный прогон «как в CI»

CI гоняет джобы: `assembleDebug`, `assembleRelease` (одноразовый ключ подписи), `test`,
`koverVerifyFull`, `lint`, `detekt`, `ktlintCheck`, `:app:assertModuleGraph`, `aalekhCheck`,
размер приложения, время сборки и `nav-graph` (`navCheck` + карта навигации).

Локальный эквивалент перед пушем (проверено — проходит целиком):

```bash
./gradlew assembleDebug testDebugUnitTest :core:domain:test :konsist:test :lint:test \
          :koverVerifyFull lint detekt ktlintCheck navCheck :app:assertModuleGraph aalekhCheck
```

Release с R8 этот прогон не собирает: ему нужен ключ подписи. Если менялись зависимости или
`app/proguard-rules.pro`, отдельно запусти команду из
[«Релизная сборка локально»](#релизная-сборка-локально) — одноразовая подпись.

Быстрая проверка одного затронутого модуля:

```bash
./gradlew :feature:<name>:impl:check ktlintCheck detekt
```

Флаги, которыми CI запускает Gradle (полезно воспроизвести при странных падениях):

```bash
./gradlew <task> --parallel --stacktrace --no-configuration-cache --no-daemon
```

📖 [docs/ci-cd.md](ci-cd.ru.md)

---

## CI/CD: чем запускается какой пайплайн

Пайплайны триггерятся **именем ветки** — отдельной команды «запустить CD» нет, достаточно пуша.

| Workflow | Триггер | Что делает |
|----------|---------|-----------|
| [`ci.yml`](../.github/workflows/ci.yml) | `push` в `master`, `pull_request`, `workflow_call` из `cd_release.yml`; правка только `**/*.md` / `docs/**` пропускает джобы кода | джобы проверок (сборка, тесты, покрытие, линтеры, граф модулей, `aalekhCheck`, `navCheck` с картой навигации) + отчёты |
| [`board.yml`](../.github/workflows/board.yml) | `push` в `feature/FM-*`, события PR | карточка задачи на доске: In Progress / In Review, недельная сводка |
| [`cd_tests.yml`](../.github/workflows/cd_tests.yml) | `push` в `tests/**` | тестовая сборка + раздача в Firebase App Distribution |
| [`cd_release.yml`](../.github/workflows/cd_release.yml) | `push` в `releases/**`, имя обязано заканчиваться на `v.X.Y.Z` | подписанные APK + AAB, публикация в Play, отчёт в Telegram, черновик GitHub Release (`0.x` — pre-release) |
| [`pages.yml`](../.github/workflows/pages.yml) | зелёный CI на `push` в `master` (`workflow_run`) | отчёты навигации и Aalekh → GitHub Pages |

```bash
# запустить релизный пайплайн версии 1.2.3
git push origin HEAD:releases/v.1.2.3

# ветка указывает на уже запушенный коммит (например, на master) — push может не запустить
# релиз (paths-ignore). Сначала проверь, есть ли прогон, и только если нет — запусти вручную,
# иначе релиз соберётся дважды
gh run list --workflow cd_release.yml --branch releases/v.1.2.3
gh workflow run cd_release.yml --ref releases/v.1.2.3
```

---

## Gradle: флаги и диагностика

| Команда / флаг | Зачем |
|----------------|-------|
| `./gradlew --stop` | остановить демонов (после смены JDK, при странных ошибках) |
| `./gradlew clean` | удалить `build/` |
| `--continue` | не останавливаться на первой ошибке (удобно для `ktlintCheck` / `detekt`) |
| `--offline` | сборка без обращения к сети |
| `--no-configuration-cache` | configuration cache включён в `gradle.properties`; отключить, если плагин с ним не дружит (Ruler) |
| `--rerun-tasks` | игнорировать up-to-date и build cache |
| `--refresh-dependencies` | перекачать зависимости |
| `--profile` | HTML-профиль сборки |
| `-Pmodules.graph.output.gv=…` | путь вывода DOT-графа модулей |
| `-PversionName=` / `-PversionCode=` | версия сборки (читаются в `AndroidAppConventionPlugin`) |
| `./gradlew tasks --all` | все задачи проекта |
| `./gradlew :app:tasks` | задачи одного модуля, сгруппированные |
| `./gradlew help --task <task>` | описание задачи и в каких модулях она есть |
| `./gradlew properties` | значения проектных свойств |
| `./gradlew buildEnvironment` | JDK демона и зависимости buildscript (версии плагинов) |
| `./gradlew :app:kotlinDslAccessorsReport` | доступные type-safe аксессоры Kotlin DSL |

Версии всех библиотек и плагинов — в [`gradle/libs.versions.toml`](../gradle/libs.versions.toml),
конвеншен-плагины `soft.divan.*` — в [`build-logic/`](../build-logic/).

---

## Если что-то сломалось

```bash
./gradlew --stop                                   # 1. прибить демонов
./gradlew <task> --no-configuration-cache          # 2. исключить configuration cache
./gradlew clean <task>                             # 3. чистая сборка модуля/проекта
./gradlew <task> --refresh-dependencies            # 4. перекачать зависимости
rm -rf .gradle build */build                       # 5. локальный кэш проекта
```

Куда смотреть при падении:

| Симптом | Отчёт |
|---------|-------|
| «Configuration cache state could not be cached» | `build/reports/configuration-cache/**/configuration-cache-report.html` |
| Любые предупреждения/проблемы сборки | `build/reports/problems/problems-report.html` |
| Падение R8 в release | `app/build/outputs/mapping/release/missing_rules.txt` |

---

## Эмулятор

`emulator` не лежит в `PATH` — он в Android SDK (`sdk.dir` из `local.properties`,
на macOS по умолчанию `~/Library/Android/sdk`):

```bash
EMU=~/Library/Android/sdk/emulator/emulator
$EMU -list-avds                                    # какие AVD есть
$EMU -avd Pixel_7 -no-snapshot-save -no-boot-anim & # запустить в фоне
adb wait-for-device                                 # дождаться подключения
adb shell getprop sys.boot_completed                # "1" = система загрузилась
adb emu kill                                        # выключить
```

---

## ADB: отладка на устройстве

Ниже подразумевается debug-сборка; для release замените пакет на `soft.divan.financemanager`.

```bash
PKG=soft.divan.financemanager.debug
```

### Установка и запуск

```bash
adb devices -l                                 # список устройств
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n $PKG/soft.divan.financemanager.presenter.MainActivity
adb shell am force-stop $PKG
adb shell pm clear $PKG                        # сбросить данные (БД, DataStore, PIN)
adb shell dumpsys package $PKG | grep -E "versionName|versionCode"
adb uninstall $PKG
```

### Логи

```bash
adb logcat -c                                            # очистить буфер
adb logcat --pid=$(adb shell pidof -s $PKG)              # только наш процесс
adb logcat --pid=$(adb shell pidof -s $PKG) "*:E"        # только ошибки
adb logcat -d -s SyncWorker WM-WorkerWrapper             # по тегам, разово
```

> В zsh шаблон приоритета обязательно в кавычках (`"*:E"`), иначе шелл попытается развернуть `*`.

### Данные приложения

```bash
adb shell run-as $PKG ls databases              # finance_manager_db.db (+ -wal, -shm)
adb shell run-as $PKG ls files/datastore        # session/token/sync/haptics/languages/currency…
adb shell run-as $PKG ls shared_prefs           # хранилище хэша PIN (feature:security)
```

Файлы создаются лениво — БД появится только после того, как экран реально к ней обратится,
а `*_preferences.preferences_pb` — после первой записи в соответствующий DataStore.

Секреты (JWT, хэш PIN) зашифрованы `CryptoManager` (AES/GCM + KeyStore) — в открытом виде
из дампа их не достать, это ожидаемо.

### Синхронизация и WorkManager

Самый быстрый способ увидеть очередь работ — встроенная диагностика WorkManager:

```bash
adb logcat -c
adb shell am broadcast -a "androidx.work.diagnostics.REQUEST_DIAGNOSTICS" -p $PKG
adb logcat -d -s WM-DiagnosticsWrkr
```

Выведет таблицу с `Job Id`, `State` и `Unique Name` — у нас это `SyncPeriodicWork`,
`SyncOneTimeWork`, `InactivityNotificationWork`.

Принудительно запустить работу по её `Job Id` (например `10`):

```bash
adb shell cmd jobscheduler run -f -n androidx.work.systemjobscheduler $PKG 10
adb logcat -d -s WM-WorkerWrapper SyncWorker
```

> ⚠️ `-n androidx.work.systemjobscheduler` обязателен: WorkManager регистрирует джобы в своём
> namespace, и без флага команда ответит `Could not find job N`. `Job Id` меняется при
> переустановке — сверяйтесь с диагностикой.

Проверить поведение в Doze:

```bash
adb shell dumpsys deviceidle force-idle
adb shell dumpsys deviceidle unforce
```

Проверить офлайн-путь (проект offline-first — это штатный сценарий):

```bash
adb shell svc wifi disable && adb shell svc data disable
adb shell svc wifi enable  && adb shell svc data enable
```

### Уведомления

Канал: `finance_manager_general` (создаётся лениво — при первом уведомлении).

```bash
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS      # API 33+, без диалога
adb shell dumpsys package $PKG | grep POST_NOTIFICATIONS           # granted=true?
adb shell dumpsys notification --noredact | grep -A4 finance_manager_general
```

Чтобы увидеть напоминание о неактивности, не дожидаясь таймера, — запустите
`InactivityNotificationWork` через `cmd jobscheduler run` (см. выше).

### UI: тема, язык, шрифт, скриншоты

```bash
adb shell cmd uimode night yes                                  # тёмная тема (night no — обратно)
adb shell cmd locale set-app-locales $PKG --locales ru-RU        # язык приложения (API 33+)
adb shell cmd locale get-app-locales $PKG
adb shell cmd locale set-app-locales $PKG --locales ""           # сбросить на системный
adb shell settings put system font_scale 1.3                     # масштаб шрифта (1.0 — обратно)
adb exec-out screencap -p > screen.png                           # скриншот
adb shell screenrecord /sdcard/demo.mp4                          # запись экрана (Ctrl+C — стоп)
adb pull /sdcard/demo.mp4
```

📖 [docs/synchronization.md](synchronization.ru.md), [docs/notifications.md](notifications.ru.md)

---

## База данных

БД — `finance_manager_db.db`; справочник категорий засевается кодом при её создании
(`SeedDatabaseCallback`). Файл **всегда зашифрован SQLCipher** ([encryption.md](encryption.ru.md)):
обычный `sqlite3` его не откроет (`file is not a database`). Ключ без участия приложения достаётся
только на уровне защиты «Без защиты ключа» (L0) — он лежит в наборе ключей открытым (`open_key`,
base64); на L1/L2 он завёрнут ключом Keystore и с устройства не извлекается.

```bash
PKG=soft.divan.financemanager.debug
# На L0: ключ из набора ключей (base64 → hex)
adb exec-out run-as $PKG cat no_backup/security/keyset.preferences_pb | strings | grep -A1 open_key
adb exec-out run-as $PKG cat databases/finance_manager_db.db     > fm.db
adb exec-out run-as $PKG cat databases/finance_manager_db.db-wal > fm.db-wal
sqlcipher fm.db "PRAGMA key = \"x'<64 hex>'\";" ".tables"   # account categories currency transactions …
```

📖 [docs/bd.md](bd.ru.md)

---

## Где лежат отчёты

| Отчёт | Путь |
|-------|------|
| Покрытие (HTML) | `build/reports/kover/htmlFull/index.html` |
| Покрытие (XML) | `build/reports/kover/reportFull.xml` |
| Detekt | `build/reports/detekt/detekt.html` (+ `.xml`, `.sarif`, `.md`) |
| Ktlint | `<модуль>/build/reports/ktlint/**` |
| Android Lint | `<модуль>/build/reports/lint-results-debug.html` |
| Юнит-тесты | `<модуль>/build/reports/tests/testDebugUnitTest/index.html` |
| Размер приложения (Ruler) | `app/build/reports/ruler/debug/report.html` |
| Время сборки | `app/build/reports/buildTimeTracker/build.csv` |
| Профиль сборки (`--profile`) | `build/reports/profile/profile-<дата>.html` |
| Проблемы configuration cache | `build/reports/configuration-cache/**/configuration-cache-report.html` |
| Проблемы сборки (Gradle) | `build/reports/problems/problems-report.html` |
| Правила, которых не хватило R8 | `app/build/outputs/mapping/release/missing_rules.txt` |
| Карта навигации | `app/build/navgraph/`, `app/build/navgallery/`, закоммиченная копия — `docs/graphs/nav_graph/` |
| Архитектура (Aalekh) | `build/reports/aalekh/index.html` (+ `aalekh-results.sarif`, `aalekh-metrics.csv`), закоммиченная копия — `docs/graphs/aalekh/` |
| APK / AAB | `app/build/outputs/apk/`, `app/build/outputs/bundle/` |

---

## Куда смотреть дальше

- [docs/README.md](README.ru.md) — оглавление всей документации
- [AGENTS.md](../AGENTS.ru.md) — правила работы с кодовой базой
- [Доска задач](https://github.com/users/IliaVoskoboinikov/projects/5) — задачи, баги, планы; процесс — [docs/task-tracking.md](task-tracking.ru.md)
- [docs/ci-cd.md](ci-cd.ru.md) — что и как проверяет CI, какие есть секреты
