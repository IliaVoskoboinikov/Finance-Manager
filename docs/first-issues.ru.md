# Первые задачи

[English](first-issues.md) · **Русский**

Проверь актуальное описание задачи и согласуй работу с сопровождающим. Для некоторых задач нужен эмулятор. Начни с [инструкции для форка](../CONTRIBUTING.ru.md). Запускай команды из корня проекта.

| Задача | Откуда начать | Что показать | Проверка |
|---|---|---|---|
| [#92](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/92) | `build-logic/convention/src/main/kotlin/Const.kt` | Переименуй обе константы SKD и ссылки на них. Сохрани compile SDK 36 и min SDK 26. | `./gradlew :app:assembleDebug` |
| [#186](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/186) | `feature/category/impl`, CategoriesScreen.kt | Сделай значок поиска видимым в обеих темах. Приложи два скриншота. | `./gradlew :app:installDebug` |
| [#207](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/207) | `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` | Добавь монохромный слой. Сравни тематические иконки на API 33+ с оригиналом на API 26. | `./gradlew :app:lintDebug` |
| [#258](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/258) | `docs/screens/`, both root READMEs | Запиши короткий сценарий гостевой операции с вымышленными данными и сделай скриншот тёмной темы. Проверь обе страницы. | `./gradlew :app:installDebug` |
| [#223](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/223) | `docs/synchronization.md`, `sync/README.md` | Выровняй заголовки по согласованному шаблону. Сохрани якоря и проверь относительные ссылки. | `git diff --check` и предпросмотр Markdown |
| [#206](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/206) | `README.md`, `README.ru.md`, `docs/screens/` | Подготовь двуязычную карточку для одной сборки. Проверь каждое утверждение по установленному APK. Графику согласуй отдельно. | `./gradlew :app:installDebug` и сравнение вручную |
| [#250](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/250) | `feature/auth/impl`, AuthEvent.kt and AuthScreen.kt | Убедись, что никто не отправляет ShowError. Удали неиспользуемое событие и ветку, проверь сообщение об ошибке входа. | `./gradlew :feature:auth:impl:testDebugUnitTest` |
| [#185](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/185) | `feature/account/impl`, AccountViewModel.kt | Раздели ошибки загрузки и сохранения. Проверь оба сценария и строки на двух языках. | `./gradlew :feature:account:impl:testDebugUnitTest` |
| [#184](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/184) | `feature/settings/impl`, AboutTheProgramScreen.kt | Исправь заголовок экрана «О программе». Проверь возврат с него и из профиля на устройстве. | `./gradlew :app:installDebug` |
| [#332](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/332) | `feature/category/impl`, CategoryPresenterMapper.kt | Передай один момент времени из внедрённых часов. Проверь обе метки времени с фиксированными часами в CategoryPresenterMapperTest.kt. | `./gradlew :feature:category:impl:testDebugUnitTest` |

Если выполнил часть работы, укажи остаток в PR. Не показывай данные аккаунта, реальные операции и уведомления на скриншотах и видео.
