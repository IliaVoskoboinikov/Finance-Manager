# Notifications

**English** · [Русский](notifications.ru.md)

Finance Manager supports a local inactivity reminder and incoming push notifications. This guide describes both mechanisms and how recipients are selected.

## Goals

- Display notifications from a library without owning WorkManager configuration or duplicating channel management across features.
- Remind users after inactivity measured from actual app use rather than process launches.
- Receive broadcasts from Firebase Console and the backend.
- Handle denied permission, disabled notifications and an uninitialized Firebase instance without crashes or repeated prompts.

## Overview

`:core:notifications` uses `DelegatingWorker` from `:core:workmanager` to schedule `@HiltWorker` jobs. `MainActivity` in `:app` reports user activity and requests runtime permission.

The module displays messages without depending on `core:data`, features or domain entities.

```mermaid
flowchart TB
    subgraph APP[":app"]
      MA["MainActivity\n(ProcessLifecycleOwner.ON_START)"]
    end

    subgraph SCHED[":core:notifications – scheduler"]
      Sched["InactivityReminderSchedulerImpl"]
    end

    subgraph WM[":core:workmanager"]
      Delegating["DelegatingWorker\n+ delegatedData()"]
    end

    subgraph WORKER[":core:notifications – worker"]
      InWorker["InactivityWorker\n(@HiltWorker)"]
    end

    subgraph FCM[":core:notifications – fcm"]
      Service["FinanceFcmService"]
      Subs["PushSubscriptionManager"]
    end

    Helper["NotificationHelper\n(channel + NotificationManagerCompat)"]

    MA -->|"onUserActive()"| Sched
    MA -->|"subscribeToBroadcasts()"| Subs
    Sched -->|"OneTimeWork + 7 days"| Delegating
    Delegating -->|"HiltWorkerFactory"| InWorker
    InWorker --> Helper
    Service --> Helper
    Firebase(["FCM"]) -->|"push"| Service
```

## Inactivity reminder

### Why count from `ON_START` instead of process startup?

`Application.onCreate()` runs for every process start. WorkManager periodically starts the process for sync (every four hours by default, see [synchronization](./synchronization.md)). Push delivery and broadcasts can also start it.

Starting the timer in `App.onCreate()` would reset it more often than it expires. Instead, use `ProcessLifecycleOwner` and `ON_START` when the app enters the foreground.

```kotlin
private val inactivityObserver = LifecycleEventObserver { _, event ->
    if (event == Lifecycle.Event.ON_START) {
        inactivityReminderScheduler.onUserActive()
    }
}
```

### Why use `OneTimeWork` instead of `PeriodicWork`?

The reminder is due seven days after the last visit. A periodic task keeps counting from the original schedule. `ExistingPeriodicWorkPolicy.REPLACE` is deprecated.

```kotlin
val request = OneTimeWorkRequestBuilder<DelegatingWorker>()
    .setInitialDelay(INACTIVITY_THRESHOLD_DAYS, TimeUnit.DAYS)
    .setInputData(InactivityWorker::class.delegatedData())
    .build()

workManager.enqueueUniqueWork(
    InactivityWorker.WORK_NAME,
    ExistingWorkPolicy.REPLACE,
    request
)
```

`REPLACE` restarts the countdown. The worker does not reschedule itself. The user gets one reminder per period of inactivity. Opening the app starts the next countdown.

## `DelegatingWorker` and `:core:workmanager`

`:app` does not implement `Configuration.Provider`. The default WorkManager factory can create workers with `(Context, WorkerParameters)` but cannot inject dependencies into `@HiltWorker`.

The workaround from [Now in Android](https://github.com/android/nowinandroid) enqueues `DelegatingWorker`. It reads the target worker name from `inputData` and resolves it through `HiltWorkerFactory`.

Originally internal to `:sync`, the worker moved to `:core:workmanager` when `:core:notifications` also needed it. A `core:* → :sync` dependency would pull in the service and its entire graph (`core:data`, Retrofit, Room and DataStore).

> An alternative would have `:app` implement `Configuration.Provider` with `HiltWorkerFactory` and remove the default `WorkManagerInitializer` from `androidx.startup`. That would enable direct scheduling of `@HiltWorker` and simplify both consumers, at the cost of changing app initialization. See [FM-109](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/109).

## Push notifications

### Addressing model

| Audience | Sender | Topic required | Status |
|---|---|---|---|
| All users via Firebase Console | Console by app ID | No | Available |
| All users via backend | FCM HTTP v1 → `/topics/all` | Yes | Available |
| Specific user or device | FCM HTTP v1 → `token` | No, requires token storage | Planned |

The topic lets the backend broadcast with one request without maintaining a device database. The device does not send its token to the backend.

### Payload

`FinanceFcmService.onMessageReceived` reads `notification` and `data` payloads. The callback runs for notification messages only in the foreground. In the background the SDK displays those notifications. Data messages always invoke the callback.

Notification IDs derive from `messageId` so distinct messages do not overwrite each other. Messages without text are ignored.

### Lazy initialization of `FirebaseMessaging`

`FirebaseMessaging.getInstance()` requires `FirebaseApp`. Direct injection would initialize the SDK while Hilt builds the graph and fail in processes without Firebase, including Robolectric tests. `PushSubscriptionManagerImpl` therefore receives `Provider<FirebaseMessaging>`. `MainActivity` initiates subscription after the Firebase `ContentProvider` has initialized the app.

## Permissions

`:core:notifications` declares `POST_NOTIFICATIONS`. `MainActivity` requests it on Android 13+. `NotificationHelper` silently skips display on denial.

`showNotification` calls `checkSelfPermission` directly because `MissingPermission` does not follow interprocedural flow. `areNotificationsEnabled()` handles disabled notifications despite granted permission.

## Targeted delivery design

Targeted push requires client and backend work. The proposed design is tracked by [FM-58](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/58) and [FM-60](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/60) for the backend.

### Backend

1. Store tokens in `device_tokens` with `user_id`, unique `token`, `platform`, `app_version`, `locale`, `timezone`, `created_at` and `last_seen_at`.
2. Authenticate through `AuthInterceptor`. `POST /api/v1/devices` upserts a token for the current user. `DELETE /api/v1/devices/{token}` removes it at logout.
3. Use service account credentials for `POST https://fcm.googleapis.com/v1/projects/{id}/messages:send` targeting `token`.
4. Remove tokens after `UNREGISTERED` and `INVALID_ARGUMENT` to avoid stale records. `SENDER_ID_MISMATCH` indicates a token from another sender.
5. Send to all tokens for a user with multiple devices.
6. Remove the old association on account change. Otherwise user B may receive personal notifications for user A.
7. Retry `5xx` and `429` with exponential backoff.

### Mobile app

1. `FinanceFcmService.onNewToken` enqueues work in WorkManager so a missing connection cannot lose the token.
2. Register on startup and after login because the server may have lost the record without token rotation.
3. On `AuthEvent.OnLogout` (see [authentication](./auth.md)), call `DELETE /devices` and `FirebaseMessaging.deleteToken()`.
4. Cache the last submitted token and user ID locally to avoid a call on every launch.
5. Put `DeviceApiService` and DTOs in `core:data`, use [DomainResult](./domain-result.md) in the repository and put `RegisterPushTokenUseCase` in `core:domain`. `:core:notifications` depends on `core:domain` only.
6. For navigation to a screen, restore the unused `deepLink` field in `NotificationMessage` and map it to `NavKey`. See [Navigation 3](./navigation3.md).

## Decisions and rationale

- `ProcessLifecycleOwner.ON_START` prevents background launches from resetting the inactivity clock.
- One-time work with `REPLACE` supports a moving deadline.
- `DelegatingWorker` moved to `:core:workmanager` for two consumers. App-level WorkManager configuration could remove it.
- Broadcasts work today. Targeted delivery requires server storage and careful token lifecycle management.

## Related tasks

| Task | Scope |
|---|---|
| [FM-58](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/58) | Targeted push epic |
| [FM-93](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/93) | Deep links to `NavKey` |
| [FM-109](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/109) | Remove `DelegatingWorker` and `:core:workmanager` |
| [FM-110](https://github.com/IliaVoskoboinikov/Finance-Manager/issues/110) | Reminder threshold and disabling |

## Key files

| File | Role |
|---|---|
| `core/notifications/.../NotificationHelperImpl.kt` | Channel, permission and display |
| `core/notifications/.../model/NotificationMessage.kt` | Message and `NotificationIds` |
| `core/notifications/.../scheduler/InactivityReminderSchedulerImpl.kt` | Restart inactivity timer |
| `core/notifications/.../worker/InactivityWorker.kt` | `@HiltWorker` displaying the reminder |
| `core/notifications/.../fcm/FinanceFcmService.kt` | Push and token rotation |
| `core/notifications/.../fcm/PushSubscriptionManager.kt` | Topic subscription |
| `core/workmanager/.../DelegatingWorker.kt` | Enqueue `@HiltWorker` |
| `app/.../presenter/MainActivity.kt` | `ON_START` → `onUserActive()` and permission request |
