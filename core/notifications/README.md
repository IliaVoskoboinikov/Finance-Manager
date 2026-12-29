# `:core:notifications`

**English** · [Русский](README.ru.md)

## Responsibility

User notifications, including local notifications, inactivity reminders and Firebase Cloud Messaging.

This module uses `finance_manager_general` for user-facing messages. `SyncNotifications` in `:sync` has its own channel for the sync foreground notification.

## Components

| Component | Role |
|---|---|
| `NotificationHelper` | Creates the channel and displays notifications. Silently skips display without permission. |
| `NotificationMessage` / `NotificationIds` | Notification model and ID registry. |
| `InactivityReminderScheduler` | Schedules an inactivity reminder. |
| `InactivityWorker` | `@HiltWorker` that displays the reminder. |
| `FinanceFcmService` | Receives push messages. |
| `PushSubscriptionManager` | Subscribes to a broadcast topic. |

### Inactivity reminder

The countdown starts when the app last entered the foreground. `MainActivity` observes `ProcessLifecycleOwner` and calls `InactivityReminderScheduler.onUserActive()` on `ON_START`. This replaces the delayed one-time work (`ExistingWorkPolicy.REPLACE`, `INACTIVITY_THRESHOLD_DAYS`).

### Push

`FinanceFcmService` reads `notification` and `data` payloads. The system calls `onMessageReceived` for notification messages only in the foreground and for data messages in all states. Notification IDs derive from `messageId` to prevent separate messages replacing each other.

The device subscribes to `all` through `PushSubscriptionManager`. The backend can broadcast with a single FCM HTTP v1 request to `/topics/all` without storing tokens. Firebase Console can broadcast by app ID without a topic. Without `google-services.json`, `FirebaseApp` is unavailable and subscription is skipped. The app still starts without push.

Device-specific delivery requires a token registration endpoint, which the backend lacks. See [notifications](../../docs/notifications.md) and [FM-58](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/58).

### Permission

The module manifest declares `POST_NOTIFICATIONS`. `MainActivity` requests permission on Android 13+. `NotificationHelper` silently skips display on denial.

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
    :core:notifications --> :core:workmanager

    classDef android-library fill:#9BF6FF,stroke:#000,stroke-width:2px,color:#000;
```
