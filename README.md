# Voice Guard

English | [Русский](README.ru.md)

Android app: while you record a voice message in a messenger (or any other app records your voice), Voice Guard automatically silences **incoming notification sounds**. Notifications still arrive and stay in the notification shade — just silently. Works on all Android 10+ devices (not only Samsung), no root required.

## Features

- **Automatic notification muting during voice recording** — the core mode.
- **Quick Settings tile** — one tap in the shade turns protection on or off.
- **App filter with two modes** — whitelist (protect only in selected apps) or blacklist (protect everywhere except selected apps). Requires usage access; on firmwares where usage statistics are unreliable, an optional Accessibility service can detect the foreground app instead.
- **Pause timer** — pause protection for 15/30/60 minutes without stopping the service; it resumes automatically.
- **Do Not Disturb fallback** — for devices where notification and ring volume are linked: calls and alarms come through, notifications are silent.
- **Recording history** — a journal of sessions: time, duration, whether notifications were muted, and which app was on screen (kept for 30 days, up to 100 entries).
- **OEM battery guide** — hints for Samsung, Xiaomi, Huawei, OPPO, vivo and others on keeping the service alive.
- **Automation support** — control from Tasker/MacroDroid via broadcasts (`com.voiceguard.android.action.SET_ENABLED` with `enabled` extra, `...PAUSE` with `minutes` extra, `...RESUME`).
- **One-tap test** — the "Test: silent notification (5 sec)" button.
- **Russian and English UI** — the language follows the system (English by default, Russian for the Russian locale).

## How it works

- The app uses Android's system API `AudioManager` (active recording configurations) and only receives the **fact** that some app is currently recording voice. It does **not** record, listen to, or store your microphone.
- While recording is active, the notification volume stream (`STREAM_NOTIFICATION`) is set to zero and restored afterwards.
- If you change the volume yourself during recording, your choice wins.
- Calls and camera recording are not treated as voice messages.
- If notification and ring volume are linked on your device (as on many Android 14+ firmwares), the app does not touch the volume and switches to the "Do Not Disturb" fallback (priority mode: calls and alarms come through, notifications are silent). Your DND settings are saved and restored after recording.
- On Android 12+ the system hides which app is recording the microphone, so the app filter relies on the app that was on screen when recording started. If the screen is off or the device is locked (a call or voice message on the lock screen), the filter is not applied — protection works as usual.

## Installation

1. Download the APK from [Releases](../../releases) (latest version).
2. Open the file on your phone. Android will ask to allow installing from this source — a standard requirement for apps outside Google Play.
3. Launch Voice Guard and enable **"Run automatically"**.
4. Optionally allow running without battery optimization (button in the app) — this stops Samsung/other firmwares from killing the service.
5. For the fallback mode on devices where notification volume is not separate from ring, grant Do Not Disturb access (button in the app).
6. For the app filter, enable "Run only in selected apps" and grant usage access.
7. Tile: in the shade tap "Edit" / "Add" and drag the **Voice Guard** tile in.

The APK is signed and ready to install right after downloading.

## Testing

The app has a "Test: silent notification (5 sec)" button — it mutes notifications for 5 seconds and posts a test notification, so you can verify it works without a second phone.

You can also test for real: enable protection, start recording a voice message in Telegram/WhatsApp and have someone send you a message — the notification arrives silently.

## Compatibility

- Android 10 (API 29) and above
- Any device: Samsung, Google Pixel, Xiaomi, OnePlus, etc.
- No root

## Building from source

Requires JDK 17 and the Android SDK (platform 36, build-tools 36.0.0).

```bash
gradle testDebugUnitTest      # unit tests
gradle assembleDebug          # debug APK
gradle assembleRelease        # release APK (signed if keystore.properties exists)
```

To sign release builds, create `keystore.properties` in the project root:

```
storeFile=release.keystore
storePassword=...
keyAlias=voiceguard
keyPassword=...
```

In GitHub Actions, signing is configured via repository secrets (Settings → Secrets and variables → Actions):
`KEYSTORE_BASE64` (release.keystore in base64), `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
If the secrets are not set, CI builds an unsigned release APK. Tests (`testDebugUnitTest`) run in CI on every push.

## License

MIT — see [LICENSE](LICENSE).
