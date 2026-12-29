# Инженерные решения Finance Manager

[English](learn.md) · **Русский**

Шесть мини-статей для студентов Android-разработки.

## Архитектура. Кто отвечает за целостность данных?

Репозиторий счетов умеет менять баланс, а репозиторий операций — сохранять расход. Оба могут быть реализованы без ошибок, но сбой между двумя вызовами оставит уменьшенный баланс без записи о расходе.

В Finance Manager **границу транзакции задаёт бизнес-сценарий**. [Сценарий создания операции][CreateTransactionAndUpdateAccountUseCaseImpl] объединяет вызовы двух репозиториев через интерфейс `TransactionRunner`. За детали отвечает [RoomTransactionRunner]. Если репозиторий сам открывает транзакцию через тот же механизм, он присоединяется к внешней. Отдельной фиксации в середине сценария не происходит.

Тонкость в том, что `DomainResult.Failure` для Kotlin — обычное возвращаемое значение. Блок Room может завершиться штатно и зафиксировать предыдущие изменения. Поэтому [rollbackOnError()][TransactionRunner] превращает ошибку в исключение внутри транзакции. После отката обёртка снова возвращает `Failure`. [Тесты вложенных транзакций][RoomTransactionRunnerTest] фиксируют этот контракт.

## Offline-first. Что переживёт остановку процесса?

Room служит источником данных для интерфейса. В [TransactionRepositoryImpl] метод `getByAccountAndPeriod()` возвращает локальный поток и отдельно запускает обновление с сервера. Благодаря этому чтение доступно без сети. Цена такого решения — локальные данные могут отставать от серверных.

Для записи важен момент сбоя. Если сначала сохранить расход, а затем запланировать отправку в памяти, процесс может завершиться между этими действиями. Для синхронизируемых данных **расход и задание на отправку попадают в одну транзакцию Room**. Задания хранятся в [Outbox](outbox.ru.md). Запуск отправки откладывается [до фиксации изменений](post-commit-sync.ru.md).

| Когда оборвалась работа | Что осталось |
|---|---|
| До фиксации транзакции | В базе нет ни нового расхода, ни задания |
| После фиксации, до отправки | Фоновая синхронизация может подобрать задание из базы |
| После обработки на сервере, до получения ответа | Клиенту неизвестно, применено ли изменение |

Последний случай требует [идемпотентности](idempotency.ru.md). В [OutboxEnqueuer] поле `entityLocalId` указывает на запись, а `idempotencyKey` — на конкретное изменение. Повтор отправки сохраняет ключ, следующая правка получает новый. Сам по себе заголовок `Idempotency-Key` не гарантирует дедупликацию. Сервер должен уметь распознавать повторные ключи.

## Авторизация. Один refresh на несколько ответов 401

Даже при HTTP 200 [AuthRepositoryImpl] проверяет, что оба токена непустые. Access token нужен для доступа к API, refresh token — для обновления пары. [AuthInterceptor] добавляет первый в заголовок `Authorization`. Когда срок его действия истекает, несколько запросов могут одновременно получить 401.

[TokenAuthenticator] передаёт токен исходного запроса в [AuthManager]. Внутри `Mutex.withLock` менеджер повторно читает сессию. Если другой запрос уже обновил токен, срабатывает ранний возврат.

```kotlin
if (authState.accessToken != oldToken) {
    return authState.accessToken
}
```

В пределах одной сессии первый запрос может обновить токен, пока второй ждёт. Второй увидит новое значение и использует его. **Один мьютекс без повторной проверки лишь выстроил бы лишние запросы в очередь.** [AuthManagerTest] проверяет, что менеджер возвращает уже обновлённый токен без нового обращения к API.

Смена токена сама по себе не доказывает, что пользователь остался прежним. Повтор запроса после смены аккаунта — [отдельная задача изоляции сессий](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/333).

## MVVM и Kotlin Flow. Почему повторная загрузка иногда ничего не делает?

В MVVM экран передаёт намерение повторить загрузку, а ViewModel решает, как обновить данные. В [HistoryViewModel] начало и конец периода хранятся в `StateFlow`. После восстановления сети период тот же. Присваивание тех же значений не создаст нового события, поэтому попытка повторить запрос через обновление дат не сработает.

Решение — включить в `combine` третий поток, счётчик повторов. Упрощённо связь потоков выглядит так.

```kotlin
combine(startDate, endDate, reloadTrigger) { start, end, _ -> start to end }
    .flatMapLatest { (start, end) -> loadPeriod(start, end) }
```

Счётчик меняется, период остаётся прежним, а `flatMapLatest` отменяет предыдущую подписку и создаёт новую. Позиция оператора важна. Если поставить `distinctUntilChanged()` сразу после `combine`, он отбросит одинаковую пару дат и снова сломает повторную загрузку.

## Модуляризация. Как связать экраны без зависимости от их реализации?

Для перехода к операции достаточно двух параметров — типа операции и необязательного идентификатора. Они образуют сериализуемый [TransactionKey] в модуле `api`. Экран, его ViewModel и регистрация маршрута через [TransactionFeatureImpl] остаются в `impl`.

Так Navigation 3 позволяет выразить переход обычным значением Kotlin. Соседняя фича зависит от контракта и может не знать о Compose-функции назначения. Цена этой независимости — **ключ становится публичным контрактом**. При изменении обязательных параметров ключа придётся учесть и вызывающие модули, и восстановление сохранённых маршрутов.

## Gradle. Как сделать архитектурное правило проверяемым?

Разделение на `api` и `impl` легко нарушить одной зависимостью. Например, разработчик добавляет `implementation(project(":feature:y:impl"))` в модуль `:feature:x:api`, чтобы переиспользовать публичный класс из реализации. Обычная компиляция может пройти успешно.

[CheckConventionsPlugin] после конфигурации проектов определяет типы модулей по их путям и проверяет граф зависимостей. Запрещённая связь приводит к ошибке сборки. Поэтому соглашение об именах модулей само становится частью архитектурного правила.

Как проверить сам запрет? [Тест на Gradle TestKit][CheckConventionsFunctionalTest] собирает временный проект с заведомо неверной зависимостью. Вызов `buildAndFail()` подтверждает сбой, а проверка текста ошибки доказывает, что сработало нужное правило. Без второй проверки тест мог бы пройти из-за опечатки в сборочном скрипте.

## Практическое руководство

### 1. Найди экран

Открой [галерею навигации](https://iliavoskoboinikov.github.io/Finance-Manager/), выбери экран и найди его сериализуемый ключ в `api` фичи. Navigation 3 восстанавливает стек по ключам. Фича регистрирует экран в `impl`, приложение собирает регистрации через Hilt.

Для новой фичи следуй [инструкции](../.agents/skills/new-module/SKILL.ru.md), зарегистрируй оба модуля в [settings](../settings.gradle.kts) и подключи к [app](../app/build.gradle.kts). Добавь экран с состоянием и превью. Разметь экран, переходы и превью, выполни `./gradlew navDump`, проверь изменения бейзлайна и запусти `./gradlew navCheck`. Статическое ребро описывает задуманный переход. На устройстве проверь возврат и восстановление процесса.

См. [границы модулей](modularization.ru.md), [Navigation 3](navigation3.ru.md) и [генерацию графа](nav-graph.ru.md).

### 2. Проследи запись

Начни с TransactionRepositoryImpl в [core/data](../core/data). Локальный идентификатор позволяет создать запись до назначения ID сервером. Room снабжает интерфейс данными без сети. Сохраняй синхронизируемое изменение и запись Outbox в одной транзакции. Запускай синхронизацию после фиксации. Сервер мог применить запрос до потери ответа. Перед повтором проверь идентификатор операции и правила чтения с сервера. Тестируй неоднозначные и успешные ответы.

Для нового репозитория определи контракт и DomainResult в [core/domain](../core/domain), реализуй преобразование в core/data и подключи реализацию через DI. Исключи DTO и сущности из контракта. Проверь откат при ошибке постановки в очередь и отмену при приостановленном вызове. Запусти `./gradlew :core:data:testDebugUnitTest`.

См. [Outbox](outbox.ru.md), [идемпотентность](idempotency.ru.md), [синхронизацию после фиксации](post-commit-sync.ru.md) и [планирование](synchronization.ru.md).

### 3. Разберись с блокировкой

SQLCipher шифрует базу. L0 хранит ключ рядом с базой, L1 оборачивает его через Android Keystore, L2 дополнительно требует разблокировки пользователем. Фоновая синхронизация не открывает заблокированную базу L2. Для одной операции используй `DatabaseHolder.withDatabase`. Для потока, который должен переподключиться после разблокировки, используй `observe`. Привязывай сетевую операцию с отложенной записью к исходному поколению данных, чтобы исключить устаревшие записи после выхода.

См. [управление ключами](encryption.ru.md) и [правила базы данных](agents/database.ru.md). Запусти тесты SQLCipher и Keystore на Android.

### 4. Измени правило сборки

Изучи [плагины](../build-logic/convention/src/main/kotlin) и их [регистрацию](../build-logic/convention/build.gradle.kts). Зарегистрируй ID плагина и класс реализации, добавь псевдоним в [каталог](../gradle/libs.versions.toml) и сначала примени в небольшом модуле. Проверь разрешённую и запрещённую зависимости. Выполни `./gradlew :app:assertModuleGraph :konsist:test aalekhCheck`.

[CI](ci-cd.ru.md) проверяет граф, тесты, покрытие и статический анализ. Перед публикацией релизные ветки проходят все проверки. См. [тестирование](testing.ru.md), [команды](commands.ru.md) и [первые задачи](first-issues.ru.md).

## Архитектурные решения

| Решение | Рассмотренная альтернатива | Следствие |
|---|---|---|
| Разделение API и реализации | Прямые зависимости от реализаций фич | Переход по публичному ключу. При сборке нужна явная регистрация. |
| Room как локальный источник данных | Заполнение экранов из сетевых ответов | Чтение работает при сбоях. Нужны тесты миграций и сверки. |
| Записи Navigation 3 принадлежат фичам | Единый список экранов | Изменения локальны. Граф нужно обновлять. |
| Постоянная очередь Outbox | Отправка прямо из UI | Задания переживают остановку. Нужна явная обработка порядка, повторов и смены владельца. |

[CreateTransactionAndUpdateAccountUseCaseImpl]: ../feature/transaction/impl/src/main/java/soft/divan/financemanager/feature/transaction/impl/domain/usecase/impl/CreateTransactionAndUpdateAccountUseCaseImpl.kt
[RoomTransactionRunner]: ../core/data/src/main/java/soft/divan/financemanager/core/data/transaction/impl/RoomTransactionRunner.kt
[TransactionRunner]: ../core/data/src/main/java/soft/divan/financemanager/core/data/transaction/TransactionRunner.kt
[RoomTransactionRunnerTest]: ../core/data/src/test/java/soft/divan/financemanager/core/data/transaction/impl/RoomTransactionRunnerTest.kt
[TransactionRepositoryImpl]: ../core/data/src/main/java/soft/divan/financemanager/core/data/repository/TransactionRepositoryImpl.kt
[OutboxEnqueuer]: ../core/data/src/main/java/soft/divan/financemanager/core/data/outbox/OutboxEnqueuer.kt
[AuthRepositoryImpl]: ../core/data/src/main/java/soft/divan/financemanager/core/data/repository/AuthRepositoryImpl.kt
[AuthInterceptor]: ../core/network/src/main/java/soft/divan/financemanager/core/network/interceptor/AuthInterceptor.kt
[TokenAuthenticator]: ../core/auth/src/main/java/soft/divan/financemanager/core/auth/data/authenticator/TokenAuthenticator.kt
[AuthManager]: ../core/auth/src/main/java/soft/divan/financemanager/core/auth/data/authenticator/AuthManager.kt
[AuthManagerTest]: ../core/auth/src/test/java/soft/divan/financemanager/core/auth/data/authenticator/AuthManagerTest.kt
[HistoryViewModel]: ../feature/history/impl/src/main/java/soft/divan/financemanager/feature/history/impl/precenter/viewModel/HistoryViewModel.kt
[TransactionKey]: ../feature/transaction/api/src/main/java/soft/divan/financemanager/feature/transaction/api/TransactionKey.kt
[TransactionFeatureImpl]: ../feature/transaction/impl/src/main/java/soft/divan/financemanager/feature/transaction/impl/navigation/TransactionFeatureImpl.kt
[CheckConventionsPlugin]: ../build-logic/convention/src/main/kotlin/CheckConventionsPlugin.kt
[CheckConventionsFunctionalTest]: ../build-logic/convention/src/test/kotlin/CheckConventionsFunctionalTest.kt
