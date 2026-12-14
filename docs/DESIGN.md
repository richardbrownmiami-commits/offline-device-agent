# PocketMind data-query feature: design as I understand it

Scope: ONE feature only. Questions about the phone's own notification, SMS and call data. Everything else is "conversation" and is not handled here. No AI, no internet, no Python. Android 11, ARMv7a 32-bit, fully offline.

## 1. The rules (yours, in plain words)

1. The feature **starts only** when the text **begins** with a fixed verb: `check`, `show`, `tell me` (`tellme`).
2. The text must also contain an **event name** (notification, sms/text, call) and at least one **field word** (a column heading or a stored value: from-name, app, time, latest, missed, ...).
3. Verb (30%) + event (30%) + one field (30%) = **90%**. Every extra distinct field adds 30% (cap 100%). **90% is the only level that starts it.**
4. Fewer matches (for example "check calls" = 60%) show no data. PocketMind only suggests words you can add.
5. Sentences that do not start with the verb, or have no event, are **conversation** and never touch this feature ("i check my mom calls", "check mom today", "hello", "calls").
6. Once started, a **session** owns the chat. Its fixed words work **only inside the session**. They never run in normal conversation.
7. The words `don't`, `stop`, `not` and the **Cancel button** end the session. `done`/`ok` end it too and show what was found.
8. A new request is accepted only after the session has ended (stop, done/ok or Cancel).
9. The **Event may change** only in two places: after Cancel (a brand-new request), or in **Stage 4** (edit) once every field of the first event is filled. Never while a probing question is open.

## 2. The sheets (fixed columns, Excel-like)

| Sheet = Event | Fixed columns |
|---|---|
| Notification | Time, From, Message, Source/App |
| SMS | Time, From, Message |
| Call | Time, From, Duration, Status (missed / received / outgoing) |
| Chat | PocketMind's own conversation (out of scope for now) |

- The **sheet name is the Event**. Once a session starts it reads **one sheet only**, so "missed" only exists in Call and "app" only in Notification. Words cannot overlap between sheets.
- "Latest" is not a column. It means the newest rows of the filtered sheet, ordered by Time.
- The original Android data is never changed. PocketMind keeps its own copy.
- A retention setting (days per sheet) deletes only PocketMind's own old rows.

## 2b. Reference words per column (decided)

Each column has a **fixed list of reference words**. A word in the user's sentence that hits a column's list is a **match for that column** (30%) and becomes that column's filter. Columns never change; only the input words point at them. Verbs (check, show, tell me), filler words (my, any, all, please) and event names are never reference words.

| Column | Reference words | What the match does |
|---|---|---|
| Time | window words: today, yesterday, this week, last N hours/days, N hours ago, since morning, hours, day | filter: Time inside that range |
| Time | order words: latest, newest, recent, last, previous | sort Time newest first, show the top rows |
| From | heading words: from, by, sender, who; **and every name stored in the From column** | filter: From = that name |
| Message | heading words: containing, about, saying, with the word (+ the text that follows) | filter: Message contains that text |
| Source/App (Notification only) | heading words: app, source, via; **every app name stored**; groups such as "bank" | filter: Source/App = that app |
| Status (Call only) | missed, received, incoming, outgoing, answered | filter: Status = that value |
| Duration (Call only) | duration, long, seconds, minutes (with a number) | filter: Duration range |

- Reference words are **per sheet**: "missed" exists only on the Call sheet, "app" only on the Notification sheet. The same word cannot point at two columns.
- A heading word such as "from" counts even when the name after it is not stored. PocketMind then says "I don't see that name" and shows the names it has.
- The lists of stored names (From values, app names) are read from the database. The other lists are fixed words in a JSON file that you maintain.

**Event words (the sheet names), to confirm:** `text`, `sms` -> SMS sheet; `notification`, `message`, `alert` -> Notification sheet (messages from apps such as WhatsApp are saved as notifications); `call` -> Call sheet.

## 2c. How filtering works (the Excel pattern)

- The **Event picks the sheet**. The sheet holds all stored rows. Nothing is filtered yet.
- Each **field the user mentions adds one filter on that column**, like switching on an Excel AutoFilter: "notification from Mom" = sheet Notification + filter From = Mom. "latest", "today", "missed" each filter or sort their own column.
- **All filters work together (AND).** The visible rows are only the rows that pass every column filter. Each new field narrows the rows further. A column with no filter shows everything.
- **"Latest" is a sort**: newest first on Time, then the top rows are shown.
- **A question is Excel's filter dropdown.** For the next column, list the distinct values that exist in the rows still visible under the other filters, with counts ("Source/App: WhatsApp (2), Messages (1)"). Ask only if there are two or more values.
- **Editing** changes one column's filter and leaves the others. "Any" or "skip" clears that column's filter.
- **Switching the Event** (Stage 4) opens another sheet and copies the filters of columns with the same name (From, Time).
- **Every answer lists the active filters**, like the funnel icons on filtered Excel columns: "Notification, From = Mom, newest first".
- **How a typed word becomes a filter value:** it is matched against the values stored in that column (exact first, then a one-letter typo). If it matches several stored values (Raj, Rajesh), that is a dropdown question. If it matches none, PocketMind says so and shows the stored values.
- **In the app:** each sheet is a database table. Each filter is a condition in a fixed query: `WHERE From = ? AND Time >= ? AND Source = ? ORDER BY Time DESC LIMIT n`. The dropdown counts are the same query with `GROUP BY` on the asked column and without that column's own filter.

## 3. The stages (one session, four stages)

**Stage 1: detect.** Uses only the global fixed words: trigger verbs, event words, heading words, stop words. It scores and either starts Stage 2 or hands the text to conversation. It does nothing else.

**Stage 2: first answer + probe** (starts with the sheet and the filters already found in the sentence).
1. Apply the filters to the sheet and count the visible rows (N).
2. N = 0: say so and offer to widen ("No missed calls from Mom today. Check earlier days?"), or ask which filter to remove.
3. N is 3 or fewer: show all rows, newest first, with the filter line. The probe is finished.
4. N is more than 3: show the **newest 3 rows**, the **total N**, and a **count breakdown** on the next column that is not filtered yet and has two or more different values in the visible rows (order: From, Time, Source/App for notifications). Then ask which value to look at. Example: "7 notifications. Newest 3: ... By app: WhatsApp 4, Messages 2, Gmail 1. Which app?"
5. The answer becomes a filter on that column, the rows shrink, and steps 1-4 repeat. It stops when N is 3 or fewer, when no unfiltered column has two or more values, or when you say any / done / stop.
6. Two questions come before any answer because no query can run: "How many hours?" (hours without a number) and an unknown name ("I don't see 'Zed'. Names I have: ...").
7. Answers in this stage are read **only against the asked column's values**, plus any, skip, all, a number (hours), yes (earlier days), and the stop and finish words.

**Stage 3: final answer.** The result when the probe ends: the rows (at most 3), the total, and the filter line.

**Stage 4: edit** (all fields of the first event are known; no question is open).
- Only the filled filters can change, using this stage's own fixed words: a new From name, a new app, a new time, `only missed`, `latest`. It never asks about missing fields. "Change from Mom to Rahul" changes From only; the other filters stay.
- **Event switch.** Here the Event can change ("now calls", "now texts", "now notifications"). The new sheet is opened and the filters that exist in both sheets carry over: **From, Time and Latest**. Columns the new sheet does not have are dropped (Source/App leaves Notification, Status and Duration leave Call). The answer comes straight away; PocketMind asks a question only if a column of the new sheet is still missing and its rows show two or more values (for example Source/App when you switch to Notification).
- Because no question is open in this stage, an event word cannot be confused with an answer.

The session ends on stop/not/don't, done/ok or the Cancel button. While it is active the chat shows a changed banner or bubble with a Cancel button. This is the only button in the chat.

## 4. Examples

| Text | Result |
|---|---|
| check latest notification from mom | verb + Notification + latest + From = 90%+. Starts. |
| show missed calls | verb + Call + Status = 90%. Starts. |
| tell me notification in hours | verb + event + time word = 90%. Starts and asks "How many hours?" |
| check calls | 60%. No data, shows words you can add. |
| check mom today | no event. Conversation. |
| i check my mom calls | does not start with the verb. Conversation. |
| (Stage 4) now calls | switches to the Call sheet, keeps From = Mom and latest, drops Source/App, answers straight away. |
| (Stage 2, a question open) now calls | the Event cannot change here; it is read as an answer, or ignored. Cancel first. |

## 5. How it is built in the APK (all Kotlin, no Python)

**Capture (read-only copies into Room tables, one table per sheet)**
- Notifications: `NotificationListenerService` (you switch on Notification access once). Time from the post time, From from the notification title, Message from the text, Source from the app name.
- SMS: `READ_SMS` permission, read `content://sms` and watch it with a `ContentObserver`. From is the contact name (via `READ_CONTACTS`) or the number.
- Calls: `READ_CALL_LOG`, read `CallLog.Calls`. Status comes from the call type, Duration from the stored seconds.
- Never request write permissions and never cancel or edit original notifications.
- A background job (WorkManager) deletes rows older than the retention days.
- `from` is a reserved word in SQL, so the stored column is named differently and the display heading stays "From".

**Index files (JSON in the APK)**
- Per sheet: heading names and their synonyms, trigger verbs, event words, status words, time words, stop/finish/any words, question texts, answer templates.
- The values of From and Source come from the database itself (the distinct stored names), cached and refreshed after each import, so you do not type contact or app names.
- Fixed groups like "bank" need a small list that you maintain.
- Hinglish, Hindi and Punjabi: a word list that converts known words to English before matching. Unknown words are ignored.

**Engine**
- A plain Kotlin state machine: `Detect` then `Probe` then `Edit`, holding the sheet and the filled fields.
- Queries are fixed templates per sheet, with bound values for From, Source, time range, status and row limit. Group counts for the questions use the same templates with `GROUP BY`.
- Time words are parsed with a small `java.time` parser (today, yesterday, last N hours or days, N hours ago, this week).
- Names are matched against the stored values (exact, then one-letter typo).
- The chat screen sends every message to the engine first if a session is active, then to the start rule, then to everything else. The engine reports its state to the UI so the banner and Cancel button appear.
- It is testable with ordinary unit tests on an in-memory database. I estimate a few hundred lines of Kotlin plus the JSON files, but I have not built or tested any of it.

## 6. What Android and the design cannot do

1. **Notification "From" is only as good as the title.** Chat apps usually put the sender (or the group name) there. Banks and system apps do not, so their "From" is the app's own title.
2. **Notifications are snapshots.** Chat apps often update one notification. Some show "3 new messages" instead of the text. Lock-screen privacy can hide the content. A notification dismissed before PocketMind sees it is lost. The listener can be stopped by the phone's battery manager.
3. **One SMS can appear twice.** It is a row in SMS and the Messages app also posts a notification. It needs a rule (for example ignore notifications from the default SMS app and dialer, whose package names Android can report). RCS chats are not in the SMS database.
4. **Words the index does not know are ignored.** A sentence can be misread without PocketMind noticing, so every answer should state the filters it used.
5. **Names must match.** "Mom" in your sentence, the contact name and a WhatsApp title can all differ.

## 7. Open decisions

1. DECIDED: show the newest 3 rows; with more than 3, add the total and a count breakdown on a column.
2. SMS duplicate rule: skip notifications from the default SMS and dialer apps?
3. DECIDED: the Event can change after Cancel, or in Stage 4 when every field of the first event is filled. (Still to confirm: only From, Time and Latest carry over.)
4. Do sentences without a leading verb never start it, even with three fields? (I assumed never.)
5. Retention default (I would suggest 30 days per sheet).

## 8. Fixed words, questions and templates, stage by stage (draft for your correction)

### Stage 1: detect (global fixed words)
- **Trigger verbs (must be the first words):** check, show, tell me, tellme.
- **Event words -> sheet:**
  - Notification: notification(s), notif(s), alert(s), message(s), msg(s)
  - SMS: sms, text(s), text message
  - Call: call(s), missed call(s), miss call, misscall
- **Column reference words:** see section 2b. Extra cues: Time: hours, day(s), week, earlier. From: from, by, sender, who. Source/App: app, source, via. Message: containing, contains, about, saying, with the word.
- **"last" rule:** "last" followed by a number and a unit (last 4 hours) is a time window. "last" alone (last notification) is an order word.
- **Stop words:** don't, dont, do not, stop, not.
- **Score:** verb 30 + event 30 + 30 for every different column hit (max 100). Starts at 90 or more with the verb first.
- **Below 90 with verb + event (60):** no data. Reply: "I can filter {sheet} by {column words}. Example: check latest notification from Mom."
- **No verb first, or no event:** conversation. This feature says nothing.
- **Stop word on a sentence that would start:** reply "Okay, I won't do that."

### Stage 2: first answer + probe (fixed templates)
- **Rows shown:** the newest 3. If more than 3 match, add the total and a breakdown on the next unfiltered column that has two or more values (order: From, Time, Source/App for notifications). Status, Duration and Message are never used for the breakdown; they filter only when you say them. "latest" counts as a Time filter, so Time is not asked after it.
- **Breakdown line templates:**
  - From: "By sender: Mom 3, Rahul 2, Neha 1. Whose {sheet}?"
  - Time: "By day: today 2, yesterday 1, older 4. For what time?"
  - Source/App: "By app: WhatsApp 4, Messages 2, Gmail 1. Which app?"
- **Other fixed questions:**
  - Hours with no number: "How many hours?"
  - Name matches several values: "{Raj} matches {Raj, Rajesh}. Which one, or say all?"
  - Name not stored: "I don't see '{Zed}' in your {sheet}. Names I have: {a, b, c}. Say one of them, or any."
  - No rows and a time filter exists: "No {status} {sheet} {from} {time}. Check earlier days?"
  - No rows otherwise: "No rows match: {filters}. Which filter should I remove?"
  - Not understood: "I didn't understand. {the same question}" (the session stays open).
- **Answer words accepted in this stage only:** any, skip, all, a stored value of the asked column, a number (for hours), yes (for "check earlier days"), and the stop and finish words.

### Stage 3: final answer (templates)
- **Header:** "{N} {status }{sheet}{ from X}{ app}{ time}:" then the newest 3 rows. If N is more than 3 and no column is left to count: "Showing the newest 3 of {N}."
- **Row formats:**
  - Notification: "{time ago} - {From} - {Message} ({Source/App})"
  - SMS: "{time ago} - {From}: {Message}"
  - Call: "{time ago} - {From} - {Status}, {duration}"
- **Filter line:** "Filters: {Sheet} / From = Mom / Source = WhatsApp / newest first".
- **Footer:** "Say a new name, app or time to change it, 'now calls / texts / notifications' to switch, or 'done'."

### Stage 4: edit (fixed words that work only here)
- **Ignored lead-in words:** now, also, instead, only, just, change to, make it, what about, how about, and.
- **New value for a column:** a stored From name, a stored app or group name, a Time word (today, yesterday, last N hours), a Status word, "containing {text}".
- **Clear one column's filter:** "any {column word}": any sender, any app, any time; or "clear from", "remove time".
- **Order:** "latest" (newest first).
- **Switch the event:** "now calls", "now texts", "now notifications" (the event word with now / switch to / what about). From, Time and the order carry over; the other columns are dropped.
- **End:** done, ok, stop, not, don't, or the Cancel button.
- **Anything else** gets "I didn't understand. Say a name, app or time to change it, or done." and the stage stays open. A new "check ..." request needs a Cancel first.

### Filters per column (how a word becomes a condition)
- **Time window:** Time between since and until (today = midnight to now; yesterday = the full day). Order words: sort Time descending, show 5.
- **From:** equals a stored value, case-insensitive. A typed name is matched in this order: exact, starts with, contains, one-letter typo. Several matches make a question.
- **Source/App:** equals a stored app name. A group word such as "bank" expands to the apps and senders listed under that group in a JSON file.
- **Status (Call):** missed, received (also incoming, answered), outgoing. Rejected and blocked calls are stored too and match "rejected" and "blocked".
- **Duration (Call):** at least or at most N seconds ("over 2 minutes", "under 30 seconds").
- **Message:** contains the text that follows the cue word (case-insensitive, up to 40 characters).
