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

Open Chat and try `check latest notification from mom`, `show missed calls`, or `tell me notification in hours`. Open the top-menu Data check screen to view stored rows, counts, sample questions, engine decisions, and the last crash.

## UI redesign check

- [ ] Open the chat and send a normal sentence; observe the thinking bubble.
- [ ] Send `check latest notification from Mom`; observe the session banner, stage stepper, rows, and filter chips.
- [ ] Press **Cancel**.
- [ ] Switch the phone to dark mode.
- [ ] Rotate the phone.

## Debug keystore secret

To sign release-refreshable debug builds with a persistent key:

1. Export or create a debug keystore with the Android debug key alias.
2. Encode it as a base64 string:
   ```sh
   base64 -w0 your-debug.keystore
   ```
3. Add the result to repository secret `DEBUG_KEYSTORE_B64`.

The build decodes the secret into `DEBUG_KEYSTORE_PATH`; without the secret it uses the normal GitHub debug key.