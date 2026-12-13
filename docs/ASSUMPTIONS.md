# Assumptions

These defaults were specified for the feature and should be treated as requirements:

- An idle session ends after 10 minutes; use one timeout constant.
- Notifications posted by the default SMS app and default dialer are not saved because corresponding SMS/call rows are captured separately.
- Retain 30 days of rows per sheet by default.
- “Message”/“messages” are notification event words; “text”/“SMS” are SMS event words.
- A sentence without a leading verb does not start a request.
- A Stage 4 event switch carries forward only From, Time, and newest-first ordering.
- If a typed name matches multiple stored values, ask the user to choose one.

No additional feature behavior is assumed here. The required `docs/DESIGN.md` is currently missing; implementation-specific assumptions must be added after that source document is provided.