<p align="center">
  <img src="docs/images/icon.png" width="96" alt="Finance Manager icon">
</p>

<h1 align="center">Finance Manager</h1>

<p align="center">
  Offline-first Android personal finance app — a showcase of a multi-module Clean Architecture
  codebase where the architecture is enforced by CI, not by code review.
</p>

<p align="center">
  <a href="https://github.com/IliaVoskoboinikov/Finance-Manager/actions/workflows/ci.yml"><img src="https://github.com/IliaVoskoboinikov/Finance-Manager/actions/workflows/ci.yml/badge.svg?branch=master" alt="CI"></a>
  <a href="https://github.com/IliaVoskoboinikov/Finance-Manager/actions/workflows/security.yml"><img src="https://github.com/IliaVoskoboinikov/Finance-Manager/actions/workflows/security.yml/badge.svg?branch=master" alt="Security"></a>
  <a href="LICENSE"><img src="https://img.shields.io/github/license/IliaVoskoboinikov/Finance-Manager" alt="License"></a>
  <img src="https://img.shields.io/badge/minSdk-26-brightgreen" alt="minSdk 26">
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin, Jetpack Compose">
  <a href="https://github.com/IliaVoskoboinikov/Finance-Manager/releases"><img src="https://img.shields.io/github/v/release/IliaVoskoboinikov/Finance-Manager?include_prereleases&label=release" alt="Latest release"></a>
  <a href="https://github.com/IliaVoskoboinikov/Finance-Manager/stargazers"><img src="https://img.shields.io/github/stars/IliaVoskoboinikov/Finance-Manager?style=flat" alt="Stars"></a>
</p>

<p align="center">
  <b>English</b> · <a href="README.ru.md">Русский</a>
</p>

[Preview APK v.0.2.0](https://github.com/IliaVoskoboinikov/Finance-Manager/releases/tag/v.0.2.0) · [Build](#getting-started) · [Gallery](https://iliavoskoboinikov.github.io/Finance-Manager/) · [Architecture](#architecture) · [Learn](docs/learn.md) · [Engineering articles (RU)](docs/learn.ru.md) · [First issues](docs/first-issues.md) · [Discussions](https://github.com/IliaVoskoboinikov/Finance-Manager/discussions)

> **Use test data only.** In v.0.2.0 PIN may fail after process death. Updates can erase records. Yandex ID sign-in is unavailable.

Choose guest mode, create an account with a zero balance, add RUB 1,000 in income and record a RUB 150 expense. Check for a RUB 850 balance and inspect history and analytics offline.

![Downloads](https://img.shields.io/github/downloads/IliaVoskoboinikov/Finance-Manager/total) Counts release asset downloads, including repeats. Active user counts are unknown.

## Screenshots

The offline demo uses sample transactions. The category names in these screenshots were translated into English for the examples.

<p align="center">
  <img src="docs/screens/en/expenses.png" width="30%" alt="Expense history">
  <img src="docs/screens/en/income.png" width="30%" alt="Income history">
  <img src="docs/screens/en/accounts.png" width="30%" alt="My accounts">
</p>
<p align="center">
  <img src="docs/screens/en/analytics.png" width="30%" alt="Analytics">
  <img src="docs/screens/en/category.png" width="30%" alt="Categories">
  <img src="docs/screens/en/settings.png" width="30%" alt="Settings">
</p>

Every screen and every `@Preview` of the app is also rendered by CI into a
[navigation map and preview gallery](https://iliavoskoboinikov.github.io/Finance-Manager/).

## Download

For Android 8.0+ download `app-release.apk` from [GitHub Releases](https://github.com/IliaVoskoboinikov/Finance-Manager/releases). Use test data only. Copy records manually before updating. The features below describe `master`. The [PIN restoration fix](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/136) is absent from v.0.2.0.

<!-- Google Play badge goes here once the app is published (FM-211). -->

## Features

- Income and expenses linked to accounts and categories, operation history.
- Accounts with balance and currency, predefined categories.
- Analytics by period, category and account.
- Background sync with a configurable interval; works fully offline.
- PIN and biometric lock, sign-in with a login or Yandex ID, or guest mode.
- Themes and design settings, in-app language switch, haptics and sounds.

## What's interesting here

A personal finance app is the domain; the point of the project is how it is built.

- **Offline-first sync.** Room is the single source of truth, the UI observes it via `Flow`, the
  network is only for background sync (WorkManager): split `localId` / `serverId`, soft deletes,
  category → account → transaction order, last-write-wins. → [docs/synchronization.md](docs/synchronization.md)
- **Navigation map generated from annotations.** Navigation 3 screens are spread across feature modules;
  `@NavDestination` / `@NavEdge` annotations are extracted at build time into a graph, and CI fails
  when the graph drifts from the committed baseline. → [docs/nav-graph.md](docs/nav-graph.md)
- **Architecture as a failing build.** [Aalekh](docs/aalekh.md) checks layers, feature isolation,
  reachability and cycles of the module graph; [Konsist](konsist/README.md) checks code placement
  (use cases, entities, DTOs, ViewModels); `assertModuleGraph` forbids `:impl → :impl` edges.
- **Own lint rules.** The [`:lint`](lint/README.md) module adds project-specific Android Lint checks,
  e.g. banning `java.util.Date` / `Calendar` in favour of `java.time`.
- **Convention plugins.** Every module is configured by a `soft.divan.*` plugin from
  [`build-logic`](build-logic/README.md); the plugins themselves are tested with Gradle TestKit.
- **Coverage gate.** Kover fails CI when line coverage of testable (non-UI, non-generated) code
  drops below 70%; the target is 90%, without code written just for the number.
  → [docs/testing.md](docs/testing.md)
- **Errors as values.** The domain layer never throws across boundaries: repositories and use cases
  return `DomainResult` with a sealed `DomainError`. → [docs/domain-result.md](docs/domain-result.md)
- **Own crypto layer.** [`CryptoManager`](core/security/README.md) (AES/GCM + Android KeyStore)
  encrypts the JWT; the PIN is hashed with PBKDF2 and salt before it is encrypted.

## Architecture

Clean Architecture + MVVM + unidirectional data flow, split into `app`, `core:*` and `feature:*`
modules; each feature has a public `:api` (navigation keys, `FeatureApi`) and a private `:impl`.

```mermaid
flowchart TB
    app[":app<br/>root navigation, DI wiring"]
    subgraph features["feature:*"]
        impl[":impl<br/>Compose UI, ViewModels"]
        api[":api<br/>NavKeys, FeatureApi"]
        other[":other-feature:api"]
    end
    subgraph core["core:*"]
        domain["core:domain<br/>pure Kotlin: entities, use cases,<br/>repository interfaces"]
        data["core:data<br/>repositories, sync managers"]
        db["core:database<br/>Room"]
        net["core:network<br/>Retrofit, OkHttp"]
        infra["core:uikit · core:security · core:auth · …"]
    end
    sync[":sync<br/>WorkManager"]

    app --> impl
    app --> api
    impl --> api
    impl --> other
    impl --> domain
    impl --> infra
    data --> domain
    data --> db
    data --> net
    sync --> data
    app --> data
    app --> sync
```

- [Architecture](docs/architecture.md) and [modularization](docs/modularization.md) — layers, data flow,
  module rules; [all modules](docs/modules.md) with their READMEs.
- [Full module graph](docs/graphs/modules_prodget/all_modules.png) (image) and the interactive
  [architecture report](https://iliavoskoboinikov.github.io/Finance-Manager/architecture/).
- [Navigation 3 setup](docs/navigation3.md) and the
  [navigation map](https://iliavoskoboinikov.github.io/Finance-Manager/nav-graph/nav-graph.html).

## Tech stack

| Area | Libraries and tools |
|------|---------------------|
| Language | Kotlin, Coroutines, Flow |
| UI | Jetpack Compose, Material 3, own components in `core:uikit` |
| Navigation | Navigation 3 (`NavKey` + `NavDisplay`), kotlinx.serialization |
| DI | Dagger Hilt |
| Storage | Room, DataStore |
| Network | Retrofit, OkHttp, Gson |
| Background work | WorkManager |
| Security | Android KeyStore, AES/GCM, PBKDF2 |
| Firebase | Crashlytics, Cloud Messaging (optional, see below) |
| Tests | JUnit 4, MockK, AssertJ, Robolectric, kotlinx-coroutines-test, Gradle TestKit |
| Quality | Detekt + compose-rules, ktlint, Android Lint + own rules, Konsist, Kover, Aalekh, dependency-guard |

Library versions live only in [`gradle/libs.versions.toml`](gradle/libs.versions.toml) and are kept up to
date by Renovate.

## Getting started

Try the [isolated offline demo](app/README.MD#offline-demo) with synthetic data from a clean clone. Run `./gradlew -PofflineDemo=true :app:installDebug` on an Android 8+ device. Open **Finance Manager Demo** and select **Open demo**. To start over, use **Settings → Profile → Reset demo** and reopen the app.

Requirements: **JDK 21** and a recent stable Android Studio (or the Android SDK with `ANDROID_HOME`).

```bash
git clone https://github.com/IliaVoskoboinikov/Finance-Manager.git
cd Finance-Manager
./gradlew :app:installDebug      # build and install the debug app
./gradlew testDebugUnitTest      # unit tests
```

No secrets are needed: a fresh clone builds and runs in guest mode. Optional configuration
(`local.properties` or environment variables, never committed):

| Key / file | What it enables |
|------------|-----------------|
| `app/google-services.json` | Crashlytics and push notifications; without it the build prints a warning |
| `YANDEX_CLIENT_ID` | sign-in with Yandex ID |

More commands — coverage, reports, graphs, ADB recipes: [docs/commands.md](docs/commands.md).

## Quality gates

Every pull request must pass, as separate CI jobs: build, unit tests, Kover coverage ≥ 70%,
Android Lint, Detekt, ktlint, Aalekh architecture check, module graph assertion, navigation graph
check, `dependency-guard` (release classpath baseline) and a secret scan. A change touching only
Markdown skips the code jobs. Details: [docs/ci-cd.md](docs/ci-cd.md).

## Documentation

**[Developing with ChatGPT and Codex](docs/chatgpt.md)** · [Русский](docs/chatgpt.ru.md)
— set up a checkout, take an FM issue, verify changes and review a PR.

Design docs live in [`docs/`](docs/README.md) in both languages. Start with [architecture](docs/architecture.md), [synchronization](docs/synchronization.md)
and [CI/CD](docs/ci-cd.md).

## Roadmap

Tasks, bugs and ideas are on the [task board](https://github.com/users/IliaVoskoboinikov/projects/5);
the path to the first release is the [v1.0 — Google Play](https://github.com/IliaVoskoboinikov/Finance-Manager/milestone/1)
milestone. After the release: data [export](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/114)
and [import](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/115),
[detailed analytics](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/116),
[onboarding](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/117),
[category budgets](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/118),
[multi-currency](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/62).

## Contributing

Questions and ideas — [Discussions](https://github.com/IliaVoskoboinikov/Finance-Manager/discussions);
bugs — [issues](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/new/choose); security
problems — privately, see [SECURITY.md](SECURITY.md). How to build, check and submit a change:
[CONTRIBUTING.md](CONTRIBUTING.md).

## License

```
Copyright 2025 Ilia Voskoboinikov

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
```

---

<p align="center">Find this project useful? Give it a ⭐ — it helps others find it.</p>
