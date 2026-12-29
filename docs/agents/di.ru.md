# Внедрение зависимостей

[English](di.md) · **Русский**

## Правила Hilt

- Используй Dagger Hilt для внедрения зависимостей.
- Добавь `@HiltAndroidApp` к Application, `@AndroidEntryPoint` к Activity и Fragment.

## Способы внедрения

- Предпочитай внедрение через конструктор внедрению через поля.
- Для привязки интерфейса к реализации используй `@Binds`. Применяй `@Provides` только для классов внешних библиотек или сложной инициализации.

## Организация

- Размещай модули Hilt в `:impl` фичи или соответствующем модуле `core`. Для синхронизации используй `:sync`, для зависимостей приложения, например `FeatureNavigationModule`, — `di/` в `app`.
- Для зависимостей приложения используй `@InstallIn(SingletonComponent::class)`, для области ViewModel — `@InstallIn(ViewModelComponent::class)`.
