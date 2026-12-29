# First contributions

**English** · [Русский](first-issues.ru.md)

These are suggested scopes for existing issues. Check the linked issue and ask the maintainer before starting. Some tasks require an emulator. Start with the [fork guide](../CONTRIBUTING.md) and run commands from the project root.

| Issue | Starting point | What to demonstrate | Check |
|---|---|---|---|
| [#92](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/92) | `build-logic/convention/src/main/kotlin/Const.kt` | Rename both SKD constants and their references. Keep compile SDK 36 and min SDK 26. | `./gradlew :app:assembleDebug` |
| [#186](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/186) | `feature/category/impl`, CategoriesScreen.kt | Make the search icon visible in both themes. Attach two screenshots. | `./gradlew :app:installDebug` |
| [#207](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/207) | `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` | Add a monochrome layer. Compare themed icons on API 33+ and the original on API 26. | `./gradlew :app:lintDebug` |
| [#258](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/258) | `docs/screens/`, both root READMEs | Record a short guest transaction with fictional data and capture dark mode. Check both rendered pages. | `./gradlew :app:installDebug` |
| [#223](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/223) | `docs/synchronization.md`, `sync/README.md` | Align headings with the agreed template, preserve anchors and check relative links. | `git diff --check` and Markdown preview |
| [#206](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/206) | `README.md`, `README.ru.md`, `docs/screens/` | Offer a bilingual listing draft for one build. Cross-check every claim against the installed APK. Coordinate graphics separately. | `./gradlew :app:installDebug` and manual comparison |
| [#250](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/250) | `feature/auth/impl`, AuthEvent.kt and AuthScreen.kt | Confirm there is no producer of ShowError, remove the dead event and branch, verify failed login feedback. | `./gradlew :feature:auth:impl:testDebugUnitTest` |
| [#185](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/185) | `feature/account/impl`, AccountViewModel.kt | Report a failed load separately from a failed save. Test both paths and check English and Russian strings. | `./gradlew :feature:account:impl:testDebugUnitTest` |
| [#184](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/184) | `feature/settings/impl`, AboutTheProgramScreen.kt | Fix the About title and verify back navigation from About and Profile on device. | `./gradlew :app:installDebug` |
| [#332](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/332) | `feature/category/impl`, CategoryPresenterMapper.kt | Pass a single instant from the injected clock. Assert both timestamps with a fixed clock in CategoryPresenterMapperTest.kt. | `./gradlew :feature:category:impl:testDebugUnitTest` |

For a partial contribution, describe what still needs work in the PR. Never include your account details, real transactions or notifications in captures.
