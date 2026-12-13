# Offline Device Agent instructions

## Product and constraints
- This is a personal-use Android application for one Android 11 phone: Kotlin, Jetpack Compose, Room/KSP, minSdk 30, targetSdk 30, 32-bit ARMv7a only (`armeabi-v7a`). Use JDK 17.
- The app must work fully offline. Never add the `INTERNET` permission, network/cloud behavior, AI/LLM, Python, model training, NLP libraries, or dependencies beyond standard Android/AndroidX (Compose, Room, WorkManager, coroutines), `org.json`, and `java.time`.
- Capture is read-only. Never modify original notifications, SMS, calls, or contacts; never call `cancelNotification`; request no write permissions.
- `docs/DESIGN.md` is the behavioral source of truth. If it is absent, stop feature implementation and state that the required document is missing in the pull request. Where a task explicitly contradicts the design, follow the task.
- Put all fixed conversation vocabulary and templates in `assets/index/*.json`, not Kotlin constants. Keep `lexicon.json` empty unless the specification changes. Normalize Unicode letters/digits without deleting Hindi or Punjabi script; unknown words are ignored and unsupported script must not crash.

## Architecture
- Keep code under `com.offlinedeviceagent` and preserve the package boundaries: `capture/` (notification/SMS/call import, contacts, retention), `data/` (Room entities and DAOs, one table per sheet), `core/` (feature/session routing and shared primitives), `feature/devicedata/` (device-data stages and query/index logic), and `ui/` (chat, setup, settings, data check).
- Keep the engine extensible for future reminders, alarms, and memory features.
- **Isolation is mandatory:** `Stage1Gate` is the only code allowed to read global trigger vocabulary (start verbs, event words, column words). Stage 2-4 vocabulary is loaded by a session and may only be read from inside that session; session classes are internal. Never put session vocabulary in a global object or router. With no active session, only Stage 1 may inspect trigger words; other text must not access the database. While a session is active, route all input only to that session.
- Use fixed query templates and bound parameters with a column whitelist. Never construct SQL from user text.

## Data, behavior, and privacy
- Preserve the specified three-sheet schema: notification(time, from_name, message, source_app), sms(time, from_name, message), call(time, from_name, duration_sec, status); index `time` and `from_name`. Use retention only on app-owned rows.
- Honor the specified capture rules, permissions, import behavior, retention settings, stage behavior, templates, session ending, and UI controls. Do not invent behavior when `docs/DESIGN.md` has the answer.
- Data check and copied reports must not expose message contents or phone numbers. Engine decision logs may include stage, matched headings, score, filters, row count, and elapsed time, but no message contents.

## Build and verification
- The CI workflow must be the single build workflow: JDK 17 + Android SDK, `./gradlew assembleDebug testDebugUnitTest`, and upload `app-debug.apk`. Set `versionCode` from `GITHUB_RUN_NUMBER`. Sign with `DEBUG_KEYSTORE_B64` only when that secret exists; otherwise use the default debug key.
- Run `./gradlew testDebugUnitTest` for local tests and report actual pass/fail counts. Never claim phone verification based on a green build; state `NOT verified` unless tested on the physical phone.
- Cover Stage 1 starts/no-starts, session stages, dialogue sequences, idle timeout, zero-read isolation, and source scanning for vocabulary leakage. Use a counting repository for the no-session isolation tests. Do not edit test sentences to hide failures.
- DAO tests use in-memory Room with Robolectric. Only after three failed attempts may they be ignored, with the reason recorded in `docs/ASSUMPTIONS.md`.
- Document unspecified choices in `docs/ASSUMPTIONS.md`. The user-provided defaults are: 10-minute idle timeout in one constant; do not save notifications from the default SMS app/dialer; 30-day per-sheet retention; “message/messages” refer to notifications and “text/sms” to SMS; no leading verb never starts a request; Stage 4 event switch carries From, Time, and newest-first ordering only; ambiguous matching names prompt the user to choose.
- The README must include the debug-keystore secret creation instructions and physical install/setup/data-check/report steps. PR descriptions must separately state build result, unit-test pass/fail counts, and phone verification (`NOT verified` when not physically tested).