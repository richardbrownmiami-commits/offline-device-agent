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
- Bank app groups contain the maintainable app names Bank, Paytm, Google Pay, PhonePe, and PayPal until `assets/index/groups.json` is edited.
- When a typed name matches multiple stored values, the session asks for a choice or `all`; unknown names display the stored names.
- No active session performs a database read. Ordinary Stage 2-4 words are present only in session JSON assets and session code.
- Data Check table previews show up to 50 newest rows; copied reports omit message text and source values/phone numbers beyond aggregate counts.
- Stage 1's distinct From and Notification Source values are cached per sheet and refreshed when the import revision advances; group vocabulary is sourced from `groups.json`.
- Per-column questions, cues, filters and breakdown ordering are stored in `assets/index/columns.json`; source groups with no currently visible member still apply the configured app list.