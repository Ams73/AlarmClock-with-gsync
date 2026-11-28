# AlarmClock with Google Sync: Plan

An Android alarm clock app in Kotlin and Jetpack Compose. Alarms can repeat daily, weekly, monthly or yearly and ring on a full-screen screen with snooze and dismiss. Scheduling has to survive reboots and time changes. Signing in with Google syncs alarms to Firestore, so they come back on a new phone.

## 1. Tech stack

| Concern | Choice | Notes |
|---|---|---|
| Language / UI | Kotlin, Jetpack Compose, Material 3 | Single activity for the main app; a separate activity for the ring screen |
| Min / target SDK | minSdk 26, targetSdk = latest stable | Android 8.0 or later gives notification channels and `java.time` without desugaring |
| Architecture | MVVM + repository, unidirectional data flow | `StateFlow` UI state, ViewModels per screen |
| DI | Hilt | Also covers `@AndroidEntryPoint` receivers and services |
| Local storage | Room (alarms), DataStore (settings) | Room is the source of truth on the device |
| Scheduling | `AlarmManager.setAlarmClock()` | Exempt from Doze and shows the alarm icon in the status bar |
| Background sync | WorkManager | Network-constrained and retried with backoff |
| Auth | Credential Manager + Sign in with Google → Firebase Auth | The legacy `GoogleSignInClient` is deprecated |
| Cloud | Cloud Firestore (Firebase BoM) | Offline persistence on, security rules per user |
| Navigation | Navigation Compose (type-safe routes) | |
| Build | Gradle Kotlin DSL + version catalog (`libs.versions.toml`) | KSP for Room and Hilt |
| Tests | JUnit5/Truth for the recurrence engine, Robolectric for receivers, Compose UI tests | |

## 2. Project structure

The app is a single `:app` module, organised by layer. The recurrence engine has no Android imports, so it can move into its own pure-Kotlin module later if needed.

```
AlarmClock-with-gsync/
├── .gitignore                      # already ignores google-services.json
├── PLAN.md
├── settings.gradle.kts
├── build.gradle.kts
├── gradle/libs.versions.toml
├── firestore.rules                 # Firestore security rules (deployed with Firebase CLI)
└── app/
    ├── build.gradle.kts
    ├── google-services.json        # move here from repo root; stays git-ignored
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── res/                # strings, default alarm sound (raw/), icons
        │   └── java/com/ams/alarmclock/
        │       ├── AlarmApp.kt                 # @HiltAndroidApp, notification channels
        │       ├── MainActivity.kt             # Compose host + NavHost
        │       │
        │       ├── domain/                     # pure Kotlin, no Android imports
        │       │   ├── model/
        │       │   │   ├── Alarm.kt            # id, time, label, rule, enabled, sound, vibrate, snooze cfg, updatedAt, deleted
        │       │   │   └── RepeatRule.kt       # sealed: Once, Daily, Weekly(days), Monthly(day, policy), Yearly(month, day)
        │       │   └── recurrence/
        │       │       └── NextTriggerCalculator.kt   # (rule, time, now, zone) -> next ZonedDateTime
        │       │
        │       ├── data/
        │       │   ├── local/                  # Room: AlarmEntity, AlarmDao, AlarmDatabase, converters
        │       │   ├── remote/                 # Firestore: AlarmDto, FirestoreAlarmSource
        │       │   ├── settings/               # DataStore: snooze length, ring timeout, theme
        │       │   └── AlarmRepository.kt      # single entry point; marks rows dirty for sync
        │       │
        │       ├── scheduling/
        │       │   ├── AlarmScheduler.kt       # schedule / cancel / rescheduleAll
        │       │   ├── AlarmReceiver.kt        # fires at trigger time -> starts RingService
        │       │   ├── BootReceiver.kt         # BOOT_COMPLETED, LOCKED_BOOT_COMPLETED, MY_PACKAGE_REPLACED
        │       │   ├── TimeChangeReceiver.kt   # TIME_SET, TIMEZONE_CHANGED
        │       │   └── ExactAlarmPermissionReceiver.kt
        │       │
        │       ├── ringing/
        │       │   ├── RingService.kt          # foreground service: sound, vibration, wake lock, timeout
        │       │   ├── RingNotification.kt     # high-priority notification with full-screen intent
        │       │   ├── RingActivity.kt         # showWhenLocked + turnScreenOn
        │       │   ├── RingScreen.kt           # Compose UI: time, label, Snooze / Dismiss
        │       │   └── AlarmActionReceiver.kt  # Snooze / Dismiss from notification buttons
        │       │
        │       ├── sync/
        │       │   ├── SyncWorker.kt           # push dirty rows, pull remote changes
        │       │   ├── SyncManager.kt          # enqueue periodic + one-off syncs, restore flow
        │       │   └── ConflictResolver.kt     # last-write-wins on updatedAt, tombstones
        │       │
        │       ├── auth/
        │       │   └── AuthRepository.kt       # Credential Manager -> Firebase Auth, sign-out
        │       │
        │       ├── ui/
        │       │   ├── theme/
        │       │   ├── navigation/AppNavHost.kt
        │       │   ├── alarmlist/              # AlarmListScreen + ViewModel (next-ring countdown, toggles)
        │       │   ├── alarmedit/              # AlarmEditScreen + ViewModel (time picker, repeat editor)
        │       │   ├── onboarding/             # permission checklist screen
        │       │   ├── account/                # sign in/out, sync status, "restore from cloud"
        │       │   └── settings/
        │       │
        │       └── di/                         # Hilt modules: database, firebase, alarm manager, clock
        └── test/ and androidTest/
```

## 3. Data model

**Alarm (Room + Firestore)**

- `id: String` is a UUID and doubles as the Firestore document ID, so the same alarm has the same identity on every device.
- `requestCode: Int` is local only, auto-assigned and never synced. It is used for `PendingIntent` request codes.
- `hour`, `minute`, `label`, `enabled`, `repeatRule`, `soundUri?`, `vibrate`, `snoozeMinutes`
- `snoozedUntil: Long?` is local only, so a snooze survives a reboot.
- Sync fields: `updatedAt` (millis), `deleted` (tombstone) and `dirty` (local only).

**Repeat rules**

| Rule | Stored as | Edge cases |
|---|---|---|
| Once | `Once` | Disabled automatically after it rings |
| Daily | `Daily` | |
| Weekly | `Weekly(days: Set<DayOfWeek>)` | One or more days. "Weekdays" is a UI preset. |
| Monthly | `Monthly(dayOfMonth: 1..31, shortMonth: CLAMP_TO_LAST_DAY \| SKIP)` | The 31st in a 30-day month or February. Default is clamp. |
| Yearly | `Yearly(month, dayOfMonth)` | 29 Feb in non-leap years: ring on 28 Feb (clamp) by default |

**Times are stored as local wall-clock time plus the rule, never as a fixed UTC instant.** The next trigger is computed with `java.time.ZonedDateTime` in the current zone. This makes 07:00 stay 07:00 across DST changes and when travelling. If 07:00 does not exist on a DST gap day, `java.time` moves it forward to the first valid time.

**Firestore layout:** `users/{uid}/alarms/{alarmId}`. The security rules allow read and write only when `request.auth.uid == uid`.

## 4. Permissions

| Permission | Why | Granted how |
|---|---|---|
| `USE_EXACT_ALARM` | Exact alarms. Granted at install for apps whose core function is an alarm clock. | Automatically. Requires a Play Console declaration that this is an alarm app. |
| `SCHEDULE_EXACT_ALARM` (`maxSdkVersion="32"`) | Exact alarms on Android 12L and older, where `USE_EXACT_ALARM` doesn't exist | Granted at install on those versions |
| `POST_NOTIFICATIONS` | The ring notification and missed-alarm notices (Android 13+) | Runtime prompt during onboarding |
| `USE_FULL_SCREEN_INTENT` | Shows the ring screen over the lock screen. On Android 14+ it is limited to calling and alarm apps. | Declared in the manifest. Check `NotificationManager.canUseFullScreenIntent()` and, if it is off, link to the settings page. |
| `FOREGROUND_SERVICE` | `RingService` keeps sound and vibration going | Normal permission |
| `FOREGROUND_SERVICE_SYSTEM_EXEMPTED` | FGS type for apps holding exact-alarm permission that keep an alarm going (Android 14+) | Normal permission. The service declares `foregroundServiceType="systemExempted"`. |
| `RECEIVE_BOOT_COMPLETED` | Re-schedules alarms after a reboot | Normal permission |
| `WAKE_LOCK` | Keeps the CPU awake while the alarm rings and the service starts | Normal permission |
| `VIBRATE` | Vibration while ringing | Normal permission |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Firebase Auth, Firestore and WorkManager network constraints | Normal permissions |

**Not requested:**
- `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`: Play restricts it, and `setAlarmClock()` is already Doze-exempt. Instead, onboarding links to the battery settings for aggressive OEMs such as Xiaomi and Samsung.
- `DISABLE_KEYGUARD`: deprecated. `setShowWhenLocked` and `setTurnScreenOn` replace it.
- Storage and media permissions: ringtones are chosen with the system `RingtoneManager` picker.

**Manifest details:**
- `BootReceiver` is `android:directBootAware="true"` so alarms can ring after a reboot before the user unlocks the phone.
- `RingActivity` uses `showWhenLocked`, `turnScreenOn`, `excludeFromRecents` and a separate `taskAffinity`.

## 5. Key reliability decisions

1. **Schedule with `setAlarmClock()` only.** Its `showIntent` opens the alarm list. Schedule only the next trigger for each alarm, then schedule the following one when the alarm rings or is dismissed.
2. **One `rescheduleAll()` path** is used on boot, app update, time or zone change, exact-alarm permission change, sync pull and sign-in restore. It is idempotent and reads Room, which is the single source of truth.
3. **Direct boot.** The Room database and settings DataStore live in device-protected storage, as in AOSP DeskClock, so they can be read before the first unlock. `LOCKED_BOOT_COMPLETED` reschedules straight from Room. Firebase and WorkManager use credential-encrypted storage, so sync is only requested once the user has unlocked. Sound URIs may not be readable before unlock, so ringing falls back to the bundled `raw/` sound.
4. **Missed alarms.** If a trigger passed while the phone was off, don't ring late. Post a "Missed alarm" notification and schedule the next occurrence.
5. **Ring flow.** `AlarmReceiver` starts `RingService` as a foreground service, which a firing exact alarm is allowed to do. `RingService` plays sound with `AudioAttributes.USAGE_ALARM` (gradually louder, set in settings), vibrates, holds a wake lock and posts the full-screen notification. That notification opens `RingActivity` on the lock screen, or shows a heads-up when the phone is in use. If nobody acts within the ring timeout (default 10 min), the alarm stops and a missed notice is posted.
6. **Snooze** saves `snoozedUntil` to Room and schedules a one-off trigger for that alarm. **Dismiss** clears the snooze, disables a one-time alarm or schedules the next occurrence, and stops the service.
7. **Sound fallback.** If `soundUri` can't be played (the file was deleted, or it is a URI from another phone after a restore), use the system default alarm sound, and if that fails, the bundled sound. An alarm must never ring silently.

## 6. Sync design

- **Offline-first.** The UI only reads and writes Room. The repository sets `dirty = true` and `updatedAt = now` on every change. Deletes are tombstones (`deleted = true`), which are purged once synced and older than 30 days.
- **SyncWorker** first pushes dirty rows as a batched write, then pulls documents with `updatedAt` greater than the last-pulled time (kept in DataStore). Conflicts are resolved last-write-wins on `updatedAt`. If anything changed, it calls `rescheduleAll()`.
- **Triggers.** A one-off sync runs after each local change (debounced), a periodic sync runs every 6–12 hours, and a sync runs on sign-in. Optionally, a Firestore snapshot listener runs while the app is in the foreground so edits appear quickly on other devices.
- **Restore on a new phone.** After sign-in, if the local database is empty, the app pulls everything, maps sound URIs to the device default, schedules enabled alarms and shows the permission onboarding. If the local database isn't empty, it merges by ID.
- **Device-specific data is never synced:** `requestCode`, `snoozedUntil`, `dirty` and exact sound URIs (only a sound title is stored as a hint).
- **Sign-out** stops sync, but local alarms stay and keep ringing.

## 7. Build order

Each phase ends in a working, testable app. Ringing comes before sync because a reliable alarm is the core product and sync is added on top.

| # | Phase | Deliverables | Done when |
|---|---|---|---|
| 0 | **Skeleton** | Gradle and version catalog, Compose theme, Hilt, Navigation, Firebase plugin. Move `google-services.json` to `app/`. | The app launches to an empty screen. CI or local build is green. |
| 1 | **Recurrence engine** | `Alarm`, `RepeatRule` and `NextTriggerCalculator` | Unit tests pass for all rules, month-end clamp and skip, 29 Feb, DST gaps and overlaps, and zone changes. |
| 2 | **Persistence** | Room entity, DAO, migrations scaffold, `AlarmRepository`, DataStore settings | Repository tests pass using an in-memory DB. |
| 3 | **Alarm list & editor UI** | List with toggles and a "next alarm in …" countdown, editor with a time picker and repeat editor, delete with undo | Alarms can be created, edited and toggled, and they persist. |
| 4 | **Scheduling** | `AlarmScheduler` using `setAlarmClock`, `AlarmReceiver` (just logs or posts a notification), schedule-on-save | An alarm 1 minute out fires in Doze (`adb shell dumpsys deviceidle force-idle`). |
| 5 | **Ringing** | `RingService`, full-screen notification, `RingActivity`/`RingScreen`, snooze and dismiss, timeout, gradual volume, sound fallback | It rings on the lock screen with the screen off. Snooze re-rings, and dismiss schedules the next occurrence. |
| 6 | **Reliability** | Boot, time-change and permission receivers, direct-boot mirror, missed-alarm handling, permissions onboarding screen | Alarms still ring after a reboot without unlocking, after a manual time or zone change, and after an app update. |
| 7 | **Google sign-in** | Credential Manager + Firebase Auth and the account screen. Register debug and release SHA-1 in Firebase. | Sign in and out works, and the UID is shown. |
| 8 | **Firestore sync** | DTO mapping, `SyncWorker`, conflict resolution, tombstones, restore flow, `firestore.rules` | Alarms created on device A appear on device B. A fresh install plus sign-in restores and schedules every alarm. The rules deny access across users (tested with the emulator suite). |
| 9 | **Polish & release** | Settings (snooze length, timeout, ramp), ringtone picker, accessibility and TalkBack, OEM battery guidance, R8 config, Play declarations (exact alarm, full-screen intent, FGS type) | Tested on the Pixel emulator plus at least one Samsung or Xiaomi device. Internal testing track uploaded. |

## 8. Testing checklist (reliability)

- [ ] Rings with the screen off, in Doze, and in battery saver
- [ ] Rings after a reboot before the first unlock (direct boot)
- [ ] Correct after manual time change, time zone change, and both DST transitions
- [ ] Monthly on the 31st and yearly on 29 Feb follow the chosen policy
- [ ] Snooze survives a reboot
- [ ] Missed alarm while powered off → notification, no late ring
- [ ] Notification permission denied → onboarding explains the problem and the alarm still schedules
- [ ] Full-screen intent revoked (Android 14+) → falls back to a heads-up notification and onboarding shows a warning
- [ ] Restore on a fresh install with no network, then once the network returns
- [ ] Two devices editing the same alarm → last write wins and neither crashes

## 9. Defaults to confirm

These are the defaults this plan uses. Change them before phase 1 if you want something else.

- Monthly on a day the month doesn't have → **ring on the last day of the month** (alternative: skip that month).
- Yearly on 29 Feb in a non-leap year → **28 Feb**.
- Ring timeout → **10 minutes**, then stop and post a missed notice (alternative: auto-snooze).
- Sync conflicts → **last write wins** for the whole alarm (no per-field merge).
- Synced data is alarms only. Settings stay on each device.
