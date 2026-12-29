# Корутины и параллельность

[English](coroutines.md) · **Русский**

## Принципы

- Соблюдай структурированную конкурентность. Всегда используй `CoroutineScope`, например `viewModelScope`.
- Никогда не используй GlobalScope.

## Диспетчеры

- Внедряй `CoroutineDispatcher` в классы, которые его используют. Не задавай `Dispatchers.IO` и `Dispatchers.Default` напрямую.
- Для интерфейса используй `Dispatchers.Main`, для диска и сети — `Dispatchers.IO`, для вычислений — `Dispatchers.Default`.

## Flow

- Используй `Flow` для потоков данных.
- Храни состояние интерфейса во ViewModel через `StateFlow`.
- В интерфейсе собирай потоки через `collectAsStateWithLifecycle()`.

## Безопасность

- Никогда не блокируй главный поток.
- Обеспечь безопасный вызов suspend-функций из главного потока.
