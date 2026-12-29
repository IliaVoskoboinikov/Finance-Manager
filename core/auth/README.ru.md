# core:auth

[English](README.md) · **Русский**

## Назначение

Модуль `core:auth` отвечает за авторизацию и сеанс.

- Хранение и получение токенов.
- Состояния Authorized, Unauthorized и Guest.
- Перехватчики и аутентификаторы OkHttp для JWT и обновления токенов.
- API авторизации, включая обмен OAuth (`POST api/v1/auth/oauth/yandex`). Устройство отправляет `accessToken` Яндекса, бэкенд проверяет его и возвращает пару `accessToken` и `refreshToken` приложения.

## Архитектура

- Слой данных реализует `TokenLocalDataSource` и `SessionLocalDataSource` через DataStore.
- Доменный слой определяет `AuthStatus`, `SessionState` и `GetAuthStatusUseCase`.
- `TokenAuthenticator` и `GuestAccessInterceptor` обеспечивают безопасность сети и автоматическое обновление токенов. Заблокированные запросы логируются без URL, заголовков и параметров.

## Зависимости

- `:core:common`
- `:core:security`
- `:core:database`
- `:core:domain`
- DataStore, Retrofit, OkHttp, Hilt.
