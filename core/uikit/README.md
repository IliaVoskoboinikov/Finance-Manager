# `:core:uikit`

**English** · [Русский](README.ru.md)

## Responsibility

`MoneyCurrencyNotice` shows the original and new currencies and asks the user to confirm the amount.

Shared UI components.

## Conventions

Detekt checks components with `io.nlopez.compose.rules` under `Compose:` in `config/detekt/detekt.yml`.

- `modifier: Modifier = Modifier` is the first optional parameter. Apply it once to the root. Put the content slot (`ListItem.content`) last.
- Name events in the present tense, e.g. `onDateSelect` and `onTimeSelect` instead of `...Selected`.
- The caller owns dialog visibility. `DeleteDialog` accepts `onDismissRequest` instead of `MutableState<Boolean>`.
- Keep `@Preview` functions `private`.
- Disable the `TopBar` action via `TopBarModel.isActionEnabled` while it runs. The button gives feedback and the ViewModel prevents duplicate writes.

## Module dependency graph

<!--region graph-->

```mermaid
---
config:
  layout: elk
  elk:
    nodePlacementStrategy: SIMPLE
---
graph TB
    :core:uikit

    classDef android-library fill:#9BF6FF,stroke:#000,stroke-width:2px,color:#000;
```
