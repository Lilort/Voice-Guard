# Voice Guard

Universal Android app that detects active voice recording and temporarily silences **notification audio only**.

## Behavior

- Notifications are still delivered and remain visible in the notification shade.
- The normal mode does **not** enter Do Not Disturb.
- The app temporarily sets the Android notification volume stream to 0 while a voice recording is active, then restores the previous value. Android documents `STREAM_NOTIFICATION` specifically as the notification volume stream and `setStreamVolume()` as the API for changing a stream's volume.
- On Android 14+ the app checks whether notification and ringtone audio share a volume group and refuses the direct method if muting notifications would also affect ringtone volume. It can then use the optional DND fallback if the user explicitly enables it.
- If the user changes notification volume manually during recording, their changed value wins on exit.
- The DND fallback is disabled by default because DND can suppress more than just notification sound.
- The app never captures or stores microphone content. It uses Android's active recording configuration API only. Android exposes active recording configurations via `AudioManager.getActiveRecordingConfigurations()` and recording callbacks.

## Compatibility

- minSdk 29 (Android 10)
- targetSdk 36
- adaptive launcher icon for modern Android
- legacy launcher assets for older devices
- optional boot/update restart when the user has enabled Voice Guard

## Build

Use Gradle 9.6 with JDK 17. GitHub Actions is included to build `app-debug.apk`.

## GitHub Actions

The workflow file is `.github/workflows/android.yml`. It installs Android 36 SDK packages, uses JDK 17 + Gradle 9.6, builds `app-debug.apk`, and uploads it as the `VoiceGuard-debug-apk` artifact.

## Main behavior test

1. Install the APK.
2. Open Voice Guard and enable automatic protection.
3. Keep notification volume above zero.
4. Start a Telegram/WhatsApp voice message recording.
5. Have another notification arrive while recording.
6. The notification should still appear in the notification shade, but its notification sound should be silent.
7. Finish the voice recording.
8. The previous notification volume should return.

The in-app test button performs the same mute operation for 5 seconds and posts a test notification so the behavior can be checked without another phone.
