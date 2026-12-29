# feature:auth:impl

**English** · [Русский](README.ru.md)

## Purpose

Implements sign-in, registration and profile screens and their ViewModels. `AuthFeatureApi` from `:feature:auth:api` registers profile and reauthentication in the tab graph and initial sign-in in the root `app` graph.

Supported methods:
- Username and password for sign-in and registration through `AuthRepository` in `:core:domain`.
- Guest mode.
- Yandex OAuth using Yandex ID SDK (`com.yandex.android:authsdk`).

## Yandex sign-in

1. The screen launches `YandexAuthSdk.contract` via `rememberLauncherForActivityResult`. The user signs in in the Yandex app or browser.
2. On `YandexAuthResult.Success`, the ViewModel passes the Yandex `access_token` to `AuthRepository.loginWithYandex(...)`, which sends it to `api/v1/auth/oauth/yandex`.
3. The backend verifies the token with Yandex and returns the app's token pair. Guest data merging and initial sync follow the regular sign-in flow.

### Configuration

Yandex ID SDK declares `client_id` in `meta-data` and the OAuth deep link through manifest placeholders. AGP fills them during app-level manifest merging, so `:app` defines them in its `build.gradle.kts`.

- `YANDEX_CLIENT_ID` is the OAuth `client_id`. `getSecret()` reads it only from the CI environment or `local.properties`. Keep it out of Git like `API_TOKEN`. Without it the build succeeds but Yandex sign-in fails.
- `YANDEX_OAUTH_HOST` is `oauth.yandex.ru`.

The `client_id` is visible in the manifest and the `yx<client_id>` redirect scheme. Keeping it outside the repository separates build configuration from source code.

This module supplies empty placeholders in `build.gradle.kts`. The navigation graph plugin enables `includeAndroidResources`, so AGP merges the SDK manifest into the unit test manifest. Missing values break the merge. The AAR is unaffected because `:app` still supplies the actual values. See [navigation graph](../../../docs/nav-graph.md).

## Dependencies

- `:feature:auth:api`, `:core:uikit`, `:core:logging-error`, `:core:auth`, `:core:domain`, `:sync`
- Yandex ID SDK, Hilt and Compose.

## Demo

Both [demo packages](../../../app/README.MD#offline-demo) support guest access only. Each reset clears only the current package’s data. The first demo screen describes a fresh database with one USD account. App updates preserve existing accounts and transactions. The profile offers a reset of the separate demo package. Repeat requests are blocked until completion. Retry if Android refuses the reset.
