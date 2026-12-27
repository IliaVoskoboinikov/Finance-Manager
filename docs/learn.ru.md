# Студентам · Как Finance Manager сохраняет расход

На счёте 1 000 ₽. Ты добавляешь расход 250 ₽, дважды нажимаешь «Сохранить», а связь пропадает. Почему в приложении должно остаться **750 ₽**? Проследи путь операции в коде.

## 1. Как открыть экран из другого модуля?

Ключ [TransactionKey] с `isIncome = false` и `transactionId = null` открывает форму нового расхода. Если передать ID существующей операции, откроется редактирование.

Соседнему модулю достаточно знать ключ из `api`. Внутри `impl` [TransactionFeatureImpl] связывает его с экраном через Navigation 3. Найди обратный пример в том же файле — переход к созданию счёта через `AccountKey()`.

## 2. Как MVVM защищает от двойного нажатия?

[TransactionScreen] показывает состояние `uiState` и отправляет нажатие в `viewModel::save`. ViewModel вызывает бизнес-логику и обновляет состояние. Так данные идут к экрану, а действия — обратно. В [TransactionViewModel] найди `launchWrite`. Пока запись идёт, повторное нажатие игнорируется. После успеха защиту сохраняет `isWriteCompleted`, после ошибки можно повторить попытку.

**Проверь себя.** Почему сумма на экране хранится в состоянии, а команда вернуться назад приходит как событие `TransactionSaved`? При повороте экрана сумму нужно отрисовать снова, а повторный переход назад закроет уже другой экран.

## 3. Почему баланс и расход меняются вместе?

В [сценарии создания расхода][CreateTransactionAndUpdateAccountUseCaseImpl] расчёт баланса и запись операции входят в одну транзакцию базы. При ошибке [`rollbackOnError()`][TransactionRunner] превращает результат `Failure` в исключение. База откатывает изменение баланса, и на счёте остаётся 1 000 ₽. [Тест отката][CreateTransactionAndUpdateAccountUseCaseImplTest] ищи по словам `rolls back when transaction creation fails`.

Здесь видна граница слоёв Clean Architecture. Сценарий вызывает `create()` через [контракт][TransactionRepository] из `core:domain`. Как записать строку в Room и поставить её в очередь, решает [реализация][TransactionRepositoryImpl] из `core:data`.

## 4. Что произойдёт без сети?

Для операций действует **offline-first**. При чтении списка метод `getByAccountAndPeriod()` отдаёт поток из локальной базы и отдельно запускает обновление с сервера. Для синхронизируемого счёта репозиторий в одной транзакции сохраняет расход и задание на отправку в [Outbox](outbox.md). Поэтому после успешной локальной записи видны 750 ₽, даже если сервер ещё не получил расход.

**Найди вторую защиту от двойного списания.** Почему сценарий вызывает `updateBalanceLocal()`? Сервер сам пересчитает баланс при получении расхода. Отдельная отправка нового баланса могла бы повторно учесть те же 250 ₽. А если сервер принял расход, но ответ потерялся, пригодится [идемпотентность](idempotency.md).

## 5. Как устроены вход и авторизация?

Сравни `login()` и `loginAsGuest()` в [AuthRepositoryImpl]. Гость входит локально. Для входа в аккаунт сервер должен подтвердить личность — это аутентификация. Даже при HTTP 200 пустой `accessToken` или `refreshToken` означает ошибку. [Тесты входа][AuthRepositoryImplTest] показывают, когда сессия не открывается.

Дальше [AuthInterceptor] добавляет к запросу заголовок `Authorization: Bearer …`, если есть токен. Решение о доступе к конкретным данным принимает сервер. Это уже авторизация.

## 6. Как Gradle проверяет архитектуру?

Плагины из [build-logic](../build-logic/README.md) задают общие правила для модулей. Например, [CheckConventionsPlugin] запрещает модулю `feature:x:api` подключать `feature:y:impl`. В [тесте Gradle TestKit][CheckConventionsFunctionalTest] временный проект нарушает это правило. Найди `buildAndFail()` и посмотри, как тест отличает ожидаемый запрет от случайного сбоя сборки.

## Практика на 10 минут

В [TransactionViewModelTest] сравни тесты `repeated save while saving` и `save is allowed again after a failure`. Предскажи, какой упадёт, если блокировать запись навсегда после первого нажатия. Проверь гипотезу в локальной копии и верни исходное условие.

```bash
./gradlew :feature:transaction:impl:testDebugUnitTest --tests '*TransactionViewModelTest'
```

Дальше — [сборка проекта](../README.ru.md#как-запустить), [архитектура](architecture.md) и [задачи для первого PR](first-issues.md).

[TransactionKey]: ../feature/transaction/api/src/main/java/soft/divan/financemanager/feature/transaction/api/TransactionKey.kt
[TransactionFeatureImpl]: ../feature/transaction/impl/src/main/java/soft/divan/financemanager/feature/transaction/impl/navigation/TransactionFeatureImpl.kt
[TransactionScreen]: ../feature/transaction/impl/src/main/java/soft/divan/financemanager/feature/transaction/impl/precenter/screens/TransactionScreen.kt
[TransactionViewModel]: ../feature/transaction/impl/src/main/java/soft/divan/financemanager/feature/transaction/impl/precenter/viewModel/TransactionViewModel.kt
[TransactionViewModelTest]: ../feature/transaction/impl/src/test/java/soft/divan/financemanager/feature/transaction/impl/precenter/viewModel/TransactionViewModelTest.kt
[CreateTransactionAndUpdateAccountUseCaseImpl]: ../feature/transaction/impl/src/main/java/soft/divan/financemanager/feature/transaction/impl/domain/usecase/impl/CreateTransactionAndUpdateAccountUseCaseImpl.kt
[CreateTransactionAndUpdateAccountUseCaseImplTest]: ../feature/transaction/impl/src/test/java/soft/divan/financemanager/feature/transaction/impl/domain/usecase/impl/CreateTransactionAndUpdateAccountUseCaseImplTest.kt
[TransactionRepository]: ../core/domain/src/main/java/soft/divan/financemanager/core/domain/repository/TransactionRepository.kt
[TransactionRepositoryImpl]: ../core/data/src/main/java/soft/divan/financemanager/core/data/repository/TransactionRepositoryImpl.kt
[AuthRepositoryImpl]: ../core/data/src/main/java/soft/divan/financemanager/core/data/repository/AuthRepositoryImpl.kt
[AuthRepositoryImplTest]: ../core/data/src/test/java/soft/divan/financemanager/core/data/repository/AuthRepositoryImplTest.kt
[AuthInterceptor]: ../core/network/src/main/java/soft/divan/financemanager/core/network/interceptor/AuthInterceptor.kt
[CheckConventionsPlugin]: ../build-logic/convention/src/main/kotlin/CheckConventionsPlugin.kt
[CheckConventionsFunctionalTest]: ../build-logic/convention/src/test/kotlin/CheckConventionsFunctionalTest.kt
[TransactionRunner]: ../core/data/src/main/java/soft/divan/financemanager/core/data/transaction/TransactionRunner.kt
