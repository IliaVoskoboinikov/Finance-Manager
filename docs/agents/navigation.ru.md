# Navigation

[English](navigation.md) · **Русский**

Проект использует **Navigation 3** (`androidx.navigation3`). Подробности и схемы —
[`docs/navigation3.md`](../navigation3.ru.md).

## Ключи вместо маршрутов
*   Каждый экран адресуется `NavKey`, а не строкой. Ключи объявляются в `:api` модуле фичи,
    обязаны быть `@Serializable` (по ним восстанавливается back stack после смерти процесса).
*   Аргументы экрана — поля ключа (`data class TransactionKey(val isIncome: Boolean, ...)`).
    Никакой ручной конкатенации маршрутов и `navArgument`.

## Границы фичи
*   Фича реализует `FeatureApi.registerEntries(scope, navigator, modifier)` и регистрирует
    в `entryProvider` **только свои** экраны: один ключ можно зарегистрировать лишь однажды.
*   Переход к соседней фиче — `navigator.goTo(ЕёKey)`, возврат — адресный
    `navigator.back(from = свойKey)` (ключ берётся из `entry<XKey> { key -> … }`). Обе операции
    идемпотентны: `goTo` ключа, который уже есть в стеке, возвращает к нему (на вершине — ничего
    не делает), а не кладёт дубль; `back(from)` ничего не делает,
    если экран уже закрыт, — так двойной тап не открывает экран дважды и не закрывает лишний.
    Безадресного `back()` у `Navigator` нет: он есть только у хоста, для системного «назад».
    `NavBackStack`/`NavDisplay` фиче недоступны — ими владеет хост.
*   Новая фича попадает в граф через `@Binds @IntoSet` в `app/di/FeatureNavigationModule.kt`.

## Хост
*   `app` владеет двумя back stack: корневым (`RootNavDisplay`: старт → авторизация →
    главный экран) и стеками вкладок (`TopLevelBackStack`, отдельный стек на вкладку).
*   Стеки создаются через `rememberNavBackStack`, поэтому переживают смерть процесса.
*   `NavDisplay` всегда получает декораторы `rememberSaveableStateHolderNavEntryDecorator()`
    и `rememberViewModelStoreNavEntryDecorator()`.
*   Экран хоста, который временно **заменяет** граф (замок), не должен терять его: граф
    оборачивается в `SaveableStateProvider` холдера (`LocalDataHost`). Nav3 чистит ViewModel
    только у ключа, ушедшего из стека, — уход всего `NavDisplay` их не трогает, поэтому у графа
    своё хранилище (`MainGraphViewModel`), и сброс сессии (стирание данных) чистит и состояние
    холдера, и это хранилище. Сигнал сброса — поколение данных из слоя данных
    (`ObserveLocalDataGenerationUseCase`), а не событие экрана замка: событие теряется, если
    экран уходит из композиции раньше, и не приходит при стирании в обход замка (фоновый выход).

## ViewModel и аргументы
*   `SavedStateHandle` не содержит аргументов навигации. Если ViewModel нужен аргумент —
    `@HiltViewModel(assistedFactory = ...)` + `@Assisted` и вызов
    `hiltViewModel<VM, VM.Factory> { it.create(...) }` из экрана.

## Разметка графа (`compose-nav-graph`)
Граф экранов собирается из аннотаций на этапе сборки — подробности в
[`docs/nav-graph.md`](../nav-graph.ru.md). Новый экран или переход обязан быть размечен:

*   `@NavDestination(route = ЕгоKey::class)` — на `@Composable`-функции экрана в `:impl`
    (не на ключе в `:api`: рёбрам нужны оба ключа, а лишние зависимости `:api → :api`
    сломают `assertModuleGraph`).
*   `@NavEdge(to = ЧужойKey::class, label = "…")` — по одной на каждый `goTo` из экрана,
    аннотация повторяемая. Для переходов, которыми владеет хост (`RootNavDisplay`),
    `from` указывается явно.
*   `@NavPreview(route = ЕгоKey::class, primary = true)` — рядом с `@Preview`, чтобы у узла
    была отрисованная миниатюра. Превью обязано быть **DI-free**: рисуй `XContent(mock)`, а не
    `XScreen()` (та тянет `hiltViewModel()` и падает в headless-рендере). Разбор нюансов
    (Lottie, YCharts, `android.hardware.*`) — [`docs/nav-graph.md`](../nav-graph.ru.md).
*   После изменения графа — `./gradlew navDump` и коммит обновлённых `*/nav/*.nav`;
    `./gradlew navCheck` проверяет, что разметка не разошлась с кодом (в CI — джоба `nav-graph`,
    расхождение валит прогон).
