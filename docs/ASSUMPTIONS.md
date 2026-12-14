# Assumptions

These defaults were specified for the feature and should be treated as requirements:

- An idle session ends after 10 minutes; use one timeout constant.
- Notifications posted by the default SMS app and default dialer are not saved because corresponding SMS/call rows are captured separately.
- Retain 30 days of rows per sheet by default.
- “Message”/“messages” are notification event words; “text”/“SMS” are SMS event words.
- A sentence without a leading verb does not start a request.
- A Stage 4 event switch carries forward only From, Time, and newest-first ordering.
- If a typed name matches multiple stored values, ask the user to choose one.

Implementation choices made because the design leaves them open:

- SMS and dialer duplicate notification rules use Android's default SMS and default dialer packages.
- The idle timeout is exactly 10 minutes and is defined once in `DeviceDataSession`.
- Bank app groups contain the maintainable app names Paytm, Google Pay, PhonePe, and PayPal until `assets/index/groups.json` is edited.
- When a typed name matches multiple stored values, the session asks for a choice or `all`; unknown names display the stored names.
- No active session performs a database read. Ordinary Stage 2-4 words are present only in session JSON assets and session code.
- Data Check table previews show up to 50 newest rows; copied reports omit message text and source values/phone numbers beyond aggregate counts.
- UI timestamps use the device's current locale and local time zone in a short clock format; the app follows system light/dark mode.
- The thinking indicator is shown for at least 400 ms even when local engine processing completes immediately; the delay is presentation-only.
- In the session stepper, the active stage comes from presentation progress callbacks; while waiting for a session response, `Probe` and `Edit` labels are inferred from the current session presentation state.