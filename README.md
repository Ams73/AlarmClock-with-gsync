# Alarm Clock with Google Sync

An Android alarm clock in Kotlin and Jetpack Compose. Alarms repeat daily, weekly, monthly or yearly, ring on a full-screen screen with snooze and dismiss, survive reboots, and sync to Firestore when you sign in with Google, so they come back on a new phone.

See [PLAN.md](PLAN.md) for the design.

## Requirements

- Android Studio (recent stable) with Android SDK Platform 37 installed
- JDK 17 or newer (Android Studio's bundled JDK works)

## Setup

1. **Firebase config.** Put `google-services.json` from the Firebase console in `app/`. It is git-ignored.
2. **Enable Google sign-in.** In Firebase console → Authentication → Sign-in method, enable **Google**.
3. **Register your signing key.** In Firebase console → Project settings → your Android app, add the SHA-1 of your debug key (and later your release key). Get it with:
   ```
   ./gradlew signingReport
   ```
   Then download `google-services.json` again.
4. **Web client ID.** Copy the *Web client ID* shown under Authentication → Sign-in method → Google → Web SDK configuration, and add it to `local.properties` (git-ignored):
   ```
   googleWebClientId=1234567890-abc123.apps.googleusercontent.com
   ```
   Without it the app still works, but the sign-in button is disabled.
5. **Firestore.** Create a Firestore database, then deploy the security rules. Use your own Firebase project ID (Project settings → General):
   ```
   firebase deploy --only firestore:rules --project <your-project-id>
   ```

## Build and test

```
./gradlew :domain:test        # recurrence, codec and conflict-resolution unit tests (no SDK needed)
./gradlew :app:assembleDebug
./gradlew :app:installDebug
```

## Manual reliability checks

Testing an alarm in Doze:

```
adb shell dumpsys deviceidle force-idle
```

Listing scheduled alarms:

```
adb shell dumpsys alarm | grep -A3 com.anindra.alarmclockwithsync
```

Work through the testing checklist in [PLAN.md](PLAN.md#8-testing-checklist-reliability) as well: reboot before unlock, time zone and DST changes, missed alarms while powered off, and restoring on a fresh install.

## Releasing on Google Play

The Play Console needs these declarations:

- **Exact alarms:** the app uses `USE_EXACT_ALARM` because its core function is an alarm clock.
- **Full-screen intent:** used for the alarm ring screen.
- **Foreground service type `systemExempted`:** used to keep a ringing alarm going.
