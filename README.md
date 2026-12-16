# Offline Device Agent

Offline Device Agent is a Kotlin/Jetpack Compose Android app that answers fixed questions about notifications, SMS, and call log rows stored locally in Room. It uses no network, AI model, NLP library, Python, or cloud service.

## Install

1. [Download the APK directly from this repository](https://github.com/richardbrownmiami-commits/offline-device-agent/raw/refs/heads/feature/offline-device-agent-foundation/downloads/app-debug.apk), or build with `./gradlew assembleDebug`.
2. Enable installation from unknown sources for the installer app.
3. Install the APK on an Android 11 ARMv7a device.

## First setup

1. Open Setup.
2. Grant SMS, call log, and contacts permissions.
3. Enable Notification access for Offline Device Agent.
4. Optionally grant the battery optimization exemption.
5. Open App info and review Android's unused-app permission setting if needed.
6. Press **Import now**.

## Use

Open Chat and try `check latest notification from Mom`, `show bank notifications`, or `check calls from`. Open the overflow-menu Data check screen to view stored rows, counts, sample questions, engine decisions, and the last crash.

## Physical phone checklist

- [ ] Open the keyboard: the input row sits directly above the keyboard with at most 8dp gap and the header is still visible.
- [ ] Send `check latest notification from Mom`: the session bar is one line, pinned, and Cancel is reachable without scrolling.
- [ ] `show bank notifications` starts a session.
- [ ] `check Mom notifications today` shows `From = Mom` in the filter line.
- [ ] `check calls from` asks `Which caller?` and shows available names.
- [ ] Rotate the phone: the chat stays.
- [ ] Switch to dark mode and confirm the screen theme.

Phone behavior and appearance remain **NOT verified** until checked on the target Android 11 ARMv7a device.

## Debug keystore secret

To sign release-refreshable debug builds with a persistent key:

1. Export or create a debug keystore with the Android debug key alias.
2. Encode it as a base64 string:
   ```sh
   base64 -w0 your-debug.keystore
   ```
3. Add the result to repository secret `DEBUG_KEYSTORE_B64`.

The build decodes the secret into `DEBUG_KEYSTORE_PATH`; without the secret it uses the normal GitHub debug key.