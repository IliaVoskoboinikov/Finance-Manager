# Модули проекта

[English](modules.md) · **Русский**

Ссылки на описания всех модулей проекта **Finance Manager**, сгруппированные по типам.
Как модули зависят друг от друга и почему так разбиты — в [modularization.md](./modularization.ru.md).

В каждом модуле есть `README.md` (в `app` — `README.MD`) на английском и `README.ru.md` на русском. В них описаны:

- ответственность;
- зависимости;

---

## Приложение

- [app](../app/README.ru.md) — сборка всех модулей, корневая навигация, DI уровня приложения

---

## Core-модули

- [core:common](../core/common/README.ru.md)
- [core:database](../core/database/README.ru.md)
- [core:data](../core/data/README.ru.md)
- [core:domain](../core/domain/README.ru.md)
- [core:network](../core/network/README.ru.md)
- [core:auth](../core/auth/README.ru.md)
- [core:security](../core/security/README.ru.md)
- [core:uikit](../core/uikit/README.ru.md)
- [core:feature-api](../core/feature-api/README.ru.md)
- [core:logging-error](../core/logging-error/README.ru.md)
- [core:notifications](../core/notifications/README.ru.md)
- [core:workmanager](../core/workmanager/README.ru.md)

---

## Feature-модули

### Счета и операции

- [feature:my-accounts:api](../feature/my-accounts/api/README.ru.md)
- [feature:my-accounts:impl](../feature/my-accounts/impl/README.ru.md)
- [feature:account:api](../feature/account/api/README.ru.md)
- [feature:account:impl](../feature/account/impl/README.ru.md)
- [feature:category:api](../feature/category/api/README.ru.md)
- [feature:category:impl](../feature/category/impl/README.ru.md)
- [feature:transaction:api](../feature/transaction/api/README.ru.md)
- [feature:transaction:impl](../feature/transaction/impl/README.ru.md)
- [feature:history:api](../feature/history/api/README.ru.md)
- [feature:history:impl](../feature/history/impl/README.ru.md)
- [feature:transactions-today:api](../feature/transactions-today/api/README.ru.md)
- [feature:transactions-today:impl](../feature/transactions-today/impl/README.ru.md)
- [feature:analysis:api](../feature/analysis/api/README.ru.md)
- [feature:analysis:impl](../feature/analysis/impl/README.ru.md)

### Настройки и оформление

- [feature:settings:api](../feature/settings/api/README.ru.md)
- [feature:settings:impl](../feature/settings/impl/README.ru.md)
- [feature:design-app:api](../feature/design-app/api/README.ru.md)
- [feature:design-app:impl](../feature/design-app/impl/README.ru.md)
- [feature:languages:api](../feature/languages/api/README.ru.md)
- [feature:languages:impl](../feature/languages/impl/README.ru.md)
- [feature:sounds:api](../feature/sounds/api/README.ru.md)
- [feature:sounds:impl](../feature/sounds/impl/README.ru.md)
- [feature:haptics:api](../feature/haptics/api/README.ru.md)
- [feature:haptics:impl](../feature/haptics/impl/README.ru.md)

### Авторизация, безопасность и система

- [feature:auth:api](../feature/auth/api/README.ru.md)
- [feature:auth:impl](../feature/auth/impl/README.ru.md)
- [feature:security:api](../feature/security/api/README.ru.md)
- [feature:security:impl](../feature/security/impl/README.ru.md)
- [feature:synchronization:api](../feature/synchronization/api/README.ru.md)
- [feature:synchronization:impl](../feature/synchronization/impl/README.ru.md)
- [feature:splash-screen:api](../feature/splash-screen/api/README.ru.md)
- [feature:splash-screen:impl](../feature/splash-screen/impl/README.ru.md)

---

## Вспомогательные модули

- [sync](../sync/README.ru.md) — фоновая синхронизация через WorkManager
- [lint](../lint/README.ru.md) — кастомные правила Android Lint
- [konsist](../konsist/README.ru.md) — архитектурные тесты уровня классов (без продуктового кода)
