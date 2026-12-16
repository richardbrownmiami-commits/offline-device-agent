package com.offlinedeviceagent.feature.devicedata

import com.offlinedeviceagent.core.DataColumn
import com.offlinedeviceagent.core.EngineDecision
import com.offlinedeviceagent.core.EngineProgress
import com.offlinedeviceagent.core.Feature
import com.offlinedeviceagent.core.NoOpEngineProgress
import com.offlinedeviceagent.core.QueryFilters
import com.offlinedeviceagent.core.Reply
import com.offlinedeviceagent.core.ReplyBreakdown
import com.offlinedeviceagent.core.ReplyRow
import com.offlinedeviceagent.core.Session
import com.offlinedeviceagent.core.SessionBanner
import com.offlinedeviceagent.core.SessionReply
import com.offlinedeviceagent.core.SheetKind
import com.offlinedeviceagent.core.SheetRepository
import com.offlinedeviceagent.core.Stage as EngineStage
import com.offlinedeviceagent.core.StartDecision
import com.offlinedeviceagent.core.TextNormalizer

class DeviceDataFeature(
    private val repository: SheetRepository,
    private val indexStore: IndexStore,
    private val recordDecision: (EngineDecision) -> Unit = {},
    private val progress: EngineProgress = NoOpEngineProgress,
) : Feature {
    private val globalIndex = indexStore.loadGlobalTriggers()
    private val gate = Stage1Gate(globalIndex)

    override fun tryStart(text: String): StartDecision {
        val startedAt = System.nanoTime()
        return when (val result = gate.evaluate(text)) {
            is GateResult.Start -> {
                val session = DeviceDataSession(
                    repository = repository,
                    indexStore = indexStore,
                    sheet = result.sheet,
                    initialColumns = result.columns,
                    score = result.score,
                    recordDecision = recordDecision,
                    progress = progress,
                )
                val firstReply = session.start(text)
                StartDecision.Started(session, firstReply)
            }
            is GateResult.NearMiss -> {
                recordDecision(
                    EngineDecision(
                        stage = "Stage 1",
                        matchedHeadings = "",
                        score = 60,
                        filters = "",
                        rowCount = 0,
                        elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000,
                    ),
                )
                StartDecision.NearMiss(result.reply)
            }
            is GateResult.Stop -> {
                recordDecision(
                    EngineDecision(
                        stage = "Stage 1",
                        matchedHeadings = "",
                        score = 90,
                        filters = "",
                        rowCount = 0,
                        elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000,
                    ),
                )
                StartDecision.NearMiss(result.reply)
            }
            GateResult.NoMatch -> {
                recordDecision(
                    EngineDecision(
                        stage = "Stage 1",
                        matchedHeadings = "",
                        score = 0,
                        filters = "",
                        rowCount = 0,
                        elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000,
                    ),
                )
                StartDecision.NoMatch
            }
        }
    }
}

internal class DeviceDataSession(
    private val repository: SheetRepository,
    private val indexStore: IndexStore,
    private var sheet: SheetKind,
    private val initialColumns: Set<DataColumn>,
    private val score: Int,
    private val recordDecision: (EngineDecision) -> Unit,
    private val progress: EngineProgress,
) : Session {
    private enum class Stage { PROBE, EDIT, CLOSED }

    private sealed interface Question {
        data object Hours : Question
        data object Earlier : Question
        data class Value(val column: DataColumn, val options: List<String>, val typed: String?) : Question
        data class Breakdown(val column: DataColumn, val values: List<String>) : Question
    }

    private var index = indexStore.loadSession(sheet)
    private val normalizerData = indexStore.loadNormalizer()
    private val normalizer = TextNormalizer(normalizerData.first, normalizerData.second)
    private var names = repository.distinctValues(sheet, DataColumn.FROM)
    private var apps = if (sheet == SheetKind.NOTIFICATION) {
        repository.distinctValues(sheet, DataColumn.SOURCE)
    } else {
        emptyList()
    }
    private val timeParser = com.offlinedeviceagent.core.TimeParser(java.time.ZoneId.systemDefault())
    private var filters = QueryFilters()
    private val filledColumns = linkedSetOf<DataColumn>()
    private var timeLabel: String? = null
    private var question: Question? = null
    private var stage = Stage.PROBE
    private var lastAnswer = ""
    override var lastReply: Reply = Reply.Text("")
        private set
    private var lastActivityMillis = System.currentTimeMillis()
    private var latestExplicit = false
    private var lastCount = 0
    private val answerWriter = AnswerWriter(::timeAgo, ::durationText)

    override val banner: SessionBanner
        get() = SessionBanner(sheet.displayName, filterLine())

    fun start(text: String): String {
        progress.stage(EngineStage.Probe, sheet.displayName)
        parseInitial(text)
        if (question != null) {
            stage = Stage.PROBE
            return withFilterLine(questionText())
        }
        return queryAndReply()
    }

    override fun handle(text: String, nowMillis: Long): SessionReply {
        if (stage == Stage.CLOSED) return SessionReply(lastAnswer, false)
        if (nowMillis - lastActivityMillis >= IDLE_TIMEOUT_MILLIS) {
            stage = Stage.CLOSED
            return SessionReply(template("idleReply"), false)
        }
        lastActivityMillis = nowMillis
        val tokens = normalizer.normalize(text)
        if (containsAnyPhrase(tokens, index.stopWords)) {
            stage = Stage.CLOSED
            return SessionReply(withFilterLine(template("stopReply")), false)
        }
        if (containsAnyPhrase(tokens, index.finishWords)) {
            stage = Stage.CLOSED
            return SessionReply(lastAnswer.ifBlank { withFilterLine(template("finishReply")) }, false)
        }

        val reply = when (stage) {
            Stage.PROBE -> {
                progress.stage(EngineStage.Probe, sheet.displayName)
                answerProbe(tokens, text)
            }
            Stage.EDIT -> {
                progress.stage(EngineStage.Edit, sheet.displayName)
                edit(tokens, text)
            }
            Stage.CLOSED -> lastAnswer
        }
        return SessionReply(
            reply,
            stage != Stage.CLOSED,
            if (stage != Stage.CLOSED) banner else null,
            if (lastReply.toPlainText() == reply) lastReply else Reply.Text(reply),
        )
    }

    override fun cancel(): SessionReply {
        stage = Stage.CLOSED
        return SessionReply(withFilterLine(template("finishReply")), false)
    }

    private fun parseInitial(text: String) {
        val tokens = normalizer.normalize(text)
        val orderHit = tokens.any { it in index.orderWords }
        latestExplicit = orderHit
        filters = filters.copy(newestFirst = true)
        if (orderHit) filledColumns += DataColumn.TIME

        val parsedTime = timeParser.parse(tokens)
        if (parsedTime != null) {
            filters = filters.copy(timeFrom = parsedTime.fromMillis, timeUntil = parsedTime.untilMillis)
            timeLabel = tokens.joinToString(" ").substringAfterLast(" ")
            filledColumns += DataColumn.TIME
        } else if (initialColumns.contains(DataColumn.TIME) && timeParser.requestedHoursWithoutNumber(tokens)) {
            question = Question.Hours
            return
        } else if (initialColumns.contains(DataColumn.TIME) && tokens.any { it in index.timeWords }) {
            filledColumns += DataColumn.TIME
        }

        if (initialColumns.contains(DataColumn.FROM)) {
            val raw = valueAfterCue(tokens, setOf("from", "by", "sender", "who"))
            if (raw.isNullOrBlank()) {
                question = Question.Value(DataColumn.FROM, names, null)
            } else {
                applyTypedValue(DataColumn.FROM, raw)
                if (question != null) return
            }
        }
        if (initialColumns.contains(DataColumn.SOURCE) && sheet == SheetKind.NOTIFICATION) {
            val raw = valueAfterCue(tokens, setOf("app", "source", "via"))
            if (raw.isNullOrBlank()) {
                question = Question.Value(DataColumn.SOURCE, apps, null)
            } else {
                applyTypedValue(DataColumn.SOURCE, raw)
                if (question != null) return
            }
        }
        if (initialColumns.contains(DataColumn.MESSAGE)) {
            val raw = valueAfterCue(tokens, setOf("containing", "contains", "about", "saying", "with", "word"))
            if (raw.isNullOrBlank()) {
                question = Question.Value(DataColumn.MESSAGE, emptyList(), null)
            } else {
                filters = filters.copy(messageContains = raw.take(MAX_MESSAGE_FILTER))
                filledColumns += DataColumn.MESSAGE
            }
        }
        if (initialColumns.contains(DataColumn.STATUS) && sheet == SheetKind.CALL) {
            val status = index.statuses.entries.firstOrNull { (_, aliases) -> tokens.any { it in aliases } }?.key
            if (status != null) {
                filters = filters.copy(status = status)
                filledColumns += DataColumn.STATUS
            }
        }
        if (initialColumns.contains(DataColumn.DURATION) && sheet == SheetKind.CALL) {
            parseDuration(tokens)?.let { (min, max) ->
                filters = filters.copy(durationMinSec = min, durationMaxSec = max)
                filledColumns += DataColumn.DURATION
            } ?: run {
                question = Question.Value(DataColumn.DURATION, emptyList(), null)
            }
        }
    }

    private fun answerProbe(tokens: List<String>, rawText: String): String {
        val pending = question
        if (pending == null) {
            val potential = resolveUnpromptedValue(tokens)
            if (potential != null) {
                question = Question.Value(potential.first, emptyList(), rawText)
                return withFilterLine(questionText())
            }
            return withFilterLine(template("notUnderstoodEdit"))
        }

        when (pending) {
            Question.Hours -> {
                val amount = tokens.firstNotNullOfOrNull { it.toLongOrNull() }
                if (amount == null || amount <= 0) {
                    return withFilterLine(template("notUnderstoodQuestion").replace("{question}", template("questionHours")))
                }
                val now = System.currentTimeMillis()
                filters = filters.copy(timeFrom = now - amount * HOUR_MILLIS, timeUntil = now)
                timeLabel = "last $amount hours"
                filledColumns += DataColumn.TIME
                question = null
            }
            Question.Earlier -> {
                if (tokens == listOf("yes")) {
                    filters = filters.copy(timeFrom = null, timeUntil = null)
                    timeLabel = null
                    filledColumns += DataColumn.TIME
                    question = null
                } else {
                    return withFilterLine(template("notUnderstoodQuestion").replace("{question}", questionText()))
                }
            }
            is Question.Value -> return answerValueQuestion(pending, tokens)
            is Question.Breakdown -> return answerBreakdown(pending, tokens)
        }
        return queryAndReply()
    }

    private fun answerValueQuestion(pending: Question.Value, tokens: List<String>): String {
        if (matchesAny(tokens, index.anyWords)) {
            question = null
            filledColumns += pending.column
            return queryAndReply()
        }
        val typed = tokens.joinToString(" ")
        val candidates = if (pending.options.isEmpty()) emptyList() else matchStoredValues(typed, pending.options)
        if (candidates.size > 1) {
            question = Question.Value(pending.column, candidates, typed)
            return withFilterLine(questionText())
        }
        if (candidates.size == 1) {
            setFilter(pending.column, candidates.single())
            question = null
            return queryAndReply()
        }
        if (pending.column == DataColumn.MESSAGE && typed.isNotBlank()) {
            filters = filters.copy(messageContains = typed.take(MAX_MESSAGE_FILTER))
            filledColumns += DataColumn.MESSAGE
            question = null
            return queryAndReply()
        }
        if (pending.column == DataColumn.DURATION) {
            parseDuration(tokens)?.let { (min, max) ->
                filters = filters.copy(durationMinSec = min, durationMaxSec = max)
                filledColumns += DataColumn.DURATION
                question = null
                return queryAndReply()
            }
        }
        question = pending.copy(typed = typed)
        return withFilterLine(unknownValueReply(pending.column, typed))
    }

    private fun answerBreakdown(pending: Question.Breakdown, tokens: List<String>): String {
        if (matchesAny(tokens, index.anyWords)) {
            filledColumns += pending.column
            question = null
            return queryAndReply()
        }
        if (pending.column == DataColumn.TIME) {
            val selected = when {
                "today" in tokens -> "today"
                "yesterday" in tokens -> "yesterday"
                "older" in tokens -> "older"
                else -> null
            }
            if (selected != null && pending.values.any { it == selected }) {
                applyTimeChoice(selected)
                filledColumns += DataColumn.TIME
                question = null
                return queryAndReply()
            }
        }
        val typed = tokens.joinToString(" ")
        val matches = matchStoredValues(typed, pending.values)
        if (matches.size == 1) {
            setFilter(pending.column, matches.single())
            question = null
            return queryAndReply()
        }
        if (matches.size > 1) {
            question = Question.Value(pending.column, matches, typed)
            return withFilterLine(questionText())
        }
        return withFilterLine(template("notUnderstoodQuestion").replace("{question}", questionText()))
    }

    private fun edit(tokens: List<String>, rawText: String): String {
        val switch = index.switchEvents.entries.firstNotNullOfOrNull { (target, aliases) ->
            aliases.firstOrNull { tokens.containsPhrase(it) }?.let { target }
        }
        if (switch != null && tokens.any { it in index.leadIns }) {
            switchSheet(switch)
            return queryAndReply()
        }

        if (tokens.any { it in index.orderWords } && DataColumn.TIME in filledColumns) {
            latestExplicit = true
            filters = filters.copy(newestFirst = true)
            return queryAndReply()
        }

        val clearColumn = if (matchesAny(tokens, index.anyWords) || tokens.any { it in index.clearWords }) {
            index.columns.entries.firstOrNull { (word, _) -> word in tokens }?.value
                ?: tokens.firstNotNullOfOrNull { token -> index.columns[token] }
        } else {
            null
        }
        if (clearColumn != null && clearColumn in filledColumns) {
            clearFilter(clearColumn)
            return queryAndReply()
        }

        val status = index.statuses.entries.firstOrNull { (_, aliases) -> tokens.any { it in aliases } }?.key
        if (status != null && DataColumn.STATUS in filledColumns) {
            filters = filters.copy(status = status)
            return queryAndReply()
        }
        val time = timeParser.parse(tokens)
        if (time != null && DataColumn.TIME in filledColumns) {
            filters = filters.copy(timeFrom = time.fromMillis, timeUntil = time.untilMillis)
            timeLabel = rawText
            return queryAndReply()
        }

        val fromMatch = findStoredValue(tokens, names)
        if (fromMatch != null && DataColumn.FROM in filledColumns) {
            return applyEditMatch(DataColumn.FROM, fromMatch)
        }
        val appMatch = findStoredValue(tokens, apps)
        if (appMatch != null && DataColumn.SOURCE in filledColumns) {
            return applyEditMatch(DataColumn.SOURCE, appMatch)
        }

        if (DataColumn.MESSAGE in filledColumns && tokens.containsAny(index.columns, DataColumn.MESSAGE)) {
            val message = valueAfterCue(tokens, setOf("containing", "contains", "about", "saying", "with", "word"))
            if (!message.isNullOrBlank()) {
                filters = filters.copy(messageContains = message.take(MAX_MESSAGE_FILTER))
                return queryAndReply()
            }
        }
        if (DataColumn.DURATION in filledColumns) {
            parseDuration(tokens)?.let { (min, max) ->
                filters = filters.copy(durationMinSec = min, durationMaxSec = max)
                return queryAndReply()
            }
        }
        return withFilterLine(template("notUnderstoodEdit"))
    }

    private fun applyEditMatch(column: DataColumn, match: ValueMatch): String {
        if (match.matches.size > 1) {
            question = Question.Value(column, match.matches, match.input)
            stage = Stage.PROBE
            return withFilterLine(questionText())
        }
        setFilter(column, match.matches.single())
        return queryAndReply()
    }

    private fun queryAndReply(): String {
        val startedAt = System.nanoTime()
        question = null
        names = repository.distinctValues(sheet, DataColumn.FROM)
        apps = if (sheet == SheetKind.NOTIFICATION) {
            repository.distinctValues(sheet, DataColumn.SOURCE)
        } else {
            emptyList()
        }
        lastCount = repository.count(sheet, filters)
        val rows = repository.rows(sheet, filters, DISPLAY_LIMIT)
        val stageName = if (stage == Stage.EDIT) "Stage 4" else "Stage 2"
        progress.stage(EngineStage.Answer, sheet.displayName)

        if (lastCount == 0) {
            val hasTime = filters.timeFrom != null || filters.timeUntil != null
            if (hasTime) {
                question = Question.Earlier
                stage = Stage.PROBE
                val reply = template("noRowsTime")
                    .replace("{status}", filters.status.orEmpty())
                    .replace("{sheet}", sheet.displayName.lowercase())
                    .replace("{from}", filters.fromName?.let { "from $it" }.orEmpty())
                    .replace("{time}", timeLabel?.let { " $it" } ?: "")
                logDecision(stageName, lastCount, startedAt)
                progress.stage(EngineStage.Probe, sheet.displayName)
                return withFilterLine(reply)
            }
            question = Question.Breakdown(DataColumn.FROM, names)
            stage = Stage.PROBE
            logDecision(stageName, lastCount, startedAt)
            progress.stage(EngineStage.Probe, sheet.displayName)
            return withFilterLine(
                template("noRows").replace("{filters}", filterLine().removePrefix("Filters: ")),
            )
        }

        if (lastCount > DISPLAY_LIMIT) {
            val breakdown = findBreakdown()
            if (breakdown != null) {
                question = Question.Breakdown(breakdown.first, breakdown.second)
                stage = Stage.PROBE
                val body = renderRows(rows, lastCount, includeFooter = false)
                val counts = repository.groupCounts(sheet, filters, breakdown.first)
                val values = counts.joinToString(", ") { "${it.value} ${it.count}" }
                val prompt = breakdownTemplate(breakdown.first).replace("{values}", values)
                    .replace("{sheet}", sheet.displayName.lowercase())
                logDecision(stageName, lastCount, startedAt)
                val complete = withFilterLine("$body\n$prompt")
                lastReply = structuredReply(body, rows, null, "$prompt\n${filterLine()}", complete, counts)
                progress.stage(EngineStage.Probe, sheet.displayName)
                return complete
            }
        }

        stage = Stage.EDIT
        val answer = renderRows(rows, lastCount, includeFooter = true)
        lastAnswer = withFilterLine(answer)
        lastReply = structuredReply(
            answer,
            rows,
            null,
            filterLine(),
            lastAnswer,
            null,
        )
        progress.stage(EngineStage.Edit, sheet.displayName)
        logDecision(stageName, lastCount, startedAt)
        return lastAnswer
    }

    private fun structuredReply(
        renderedRows: String,
        rows: List<com.offlinedeviceagent.core.StoredRow>,
        breakdown: ReplyBreakdown?,
        questionAndFilters: String,
        plainText: String,
        counts: List<com.offlinedeviceagent.core.ValueCount>?,
    ): Reply.Data {
        val lines = renderedRows.lines()
        val header = lines.firstOrNull().orEmpty()
        val footer = index.templates["footer"]
        val extractedBreakdown = breakdown ?: counts?.let { values ->
            val column = index.breakdownOrder.firstOrNull { it !in filledColumns } ?: return@let null
            ReplyBreakdown(
                label = when (column) {
                    DataColumn.FROM -> "By sender"
                    DataColumn.TIME -> "By day"
                    else -> "By app"
                },
                values = values,
            )
        }
        val question = questionAndFilters.lineSequence().firstOrNull {
            it.startsWith("Which ") || it.startsWith("Whose ") || it.startsWith("For what ")
        }
        return answerWriter.data(
            sheet = sheet,
            header = header,
            rows = rows,
            breakdown = extractedBreakdown,
            filters = filterLine().removePrefix("Filters: ").split(" / ").map { item ->
                when (item) {
                    "newest first" -> "Newest first"
                    else -> item.replace(" = ", ": ")
                }
            },
            question = question,
            footer = footer.takeIf { question == null },
            plainText = plainText,
        )
    }

    private fun renderRows(rows: List<com.offlinedeviceagent.core.StoredRow>, count: Int, includeFooter: Boolean): String {
        val headerKey = if (count > DISPLAY_LIMIT) "countHeader" else "header"
        val header = template(headerKey)
            .replace("{count}", count.toString())
            .replace("{sheet}", sheet.displayName.lowercase())
            .replace("{filters}", filterLine().removePrefix("Filters: "))
            .replace("{shown}", rows.size.toString())
        val formattedRows = rows.map { row ->
            val values = mapOf(
                "{time}" to timeAgo(row.time),
                "{from}" to row.fromName,
                "{message}" to row.message.orEmpty(),
                "{source}" to row.sourceApp.orEmpty(),
                "{status}" to row.status.orEmpty(),
                "{duration}" to durationText(row.durationSec ?: 0L),
            )
            val key = when (sheet) {
                SheetKind.NOTIFICATION -> "rowNotification"
                SheetKind.SMS -> "rowSms"
                SheetKind.CALL -> "rowCall"
            }
            values.entries.fold(template(key)) { text, (placeholder, value) -> text.replace(placeholder, value) }
        }
        val parts = mutableListOf(header)
        parts += formattedRows
        if (count > DISPLAY_LIMIT && findBreakdown() == null) {
            parts += template("showing").replace("{shown}", rows.size.toString()).replace("{count}", count.toString())
        }
        if (includeFooter) parts += template("footer")
        return parts.joinToString("\n")
    }

    private fun findBreakdown(): Pair<DataColumn, List<String>>? {
        for (column in index.breakdownOrder) {
            if (column in filledColumns) continue
            val counts = repository.groupCounts(sheet, filters, column)
            if (counts.size >= 2) return column to counts.map { it.value }
        }
        return null
    }

    private fun breakdownTemplate(column: DataColumn): String {
        val key = when (column) {
            DataColumn.FROM -> "breakdownFrom"
            DataColumn.TIME -> "breakdownTime"
            DataColumn.SOURCE -> "breakdownSource"
            else -> "notUnderstoodEdit"
        }
        return template(key)
    }

    private fun questionText(): String = when (val current = question) {
        Question.Hours -> template("questionHours")
        Question.Earlier -> template("notRowsTimeQuestion")
        is Question.Value -> {
            if (current.options.isEmpty()) {
                when (current.column) {
                    DataColumn.FROM -> template("askFrom")
                    DataColumn.SOURCE -> template("askSource")
                    DataColumn.MESSAGE -> template("askMessage")
                    DataColumn.DURATION -> template("askDuration")
                    else -> template("askFrom")
                }
            } else if (current.typed != null && current.options.size > 1) {
                template("questionMultiple")
                    .replace("{matches}", current.typed)
                    .replace("{values}", current.options.joinToString(", "))
            } else {
                unknownValueReply(current.column, current.typed.orEmpty())
            }
        }
        is Question.Breakdown -> breakdownTemplate(current.column).replace(
            "{values}",
            repository.groupCounts(sheet, filters, current.column).joinToString(", ") { "${it.value} ${it.count}" },
        ).replace("{sheet}", sheet.displayName.lowercase())
        null -> template("notUnderstoodEdit")
    }

    private fun unknownValueReply(column: DataColumn, value: String): String {
        val values = when (column) {
            DataColumn.FROM -> names
            DataColumn.SOURCE -> apps
            else -> emptyList()
        }
        return template("questionUnknownName")
            .replace("{value}", value)
            .replace("{sheet}", sheet.displayName.lowercase())
            .replace("{values}", values.take(20).joinToString(", "))
    }

    private fun applyTypedValue(column: DataColumn, typed: String) {
        if (column == DataColumn.SOURCE) {
            val group = index.groups[typed.lowercase()]
            if (group != null) {
                val matchingApps = apps.filter { app -> group.apps.any { app.equals(it, true) } }
                if (matchingApps.isNotEmpty()) {
                    filters = filters.copy(sourceApps = matchingApps)
                    filledColumns += DataColumn.SOURCE
                    return
                }
            }
        }
        val values = if (column == DataColumn.FROM) names else apps
        val matches = matchStoredValues(typed, values)
        when {
            matches.size == 1 -> setFilter(column, matches.single())
            matches.size > 1 -> question = Question.Value(column, matches, typed)
            else -> question = Question.Value(column, values, typed)
        }
    }

    private fun setFilter(column: DataColumn, value: String) {
        filters = when (column) {
            DataColumn.FROM -> filters.copy(fromName = value, fromNames = null)
            DataColumn.SOURCE -> filters.copy(sourceApp = value, sourceApps = null)
            DataColumn.MESSAGE -> filters.copy(messageContains = value.take(MAX_MESSAGE_FILTER))
            DataColumn.STATUS -> filters.copy(status = value)
            DataColumn.TIME -> {
                val range = timeParser.parse(TextNormalizer.tokenize(value))
                if (range == null) filters else filters.copy(timeFrom = range.fromMillis, timeUntil = range.untilMillis)
            }
            DataColumn.DURATION -> filters
        }
        filledColumns += column
    }

    private fun clearFilter(column: DataColumn) {
        filters = when (column) {
            DataColumn.TIME -> filters.copy(timeFrom = null, timeUntil = null)
            DataColumn.FROM -> filters.copy(fromName = null, fromNames = null)
            DataColumn.MESSAGE -> filters.copy(messageContains = null)
            DataColumn.SOURCE -> filters.copy(sourceApp = null, sourceApps = null)
            DataColumn.STATUS -> filters.copy(status = null)
            DataColumn.DURATION -> filters.copy(durationMinSec = null, durationMaxSec = null)
        }
        if (column == DataColumn.TIME) {
            timeLabel = null
            latestExplicit = false
        }
        filledColumns.remove(column)
    }

    private fun switchSheet(nextSheet: SheetKind) {
        val carryTimeFrom = filters.timeFrom
        val carryTimeUntil = filters.timeUntil
        val carryFrom = filters.fromName
        val carryFromNames = filters.fromNames
        sheet = nextSheet
        index = indexStore.loadSession(sheet)
        names = repository.distinctValues(sheet, DataColumn.FROM)
        apps = if (sheet == SheetKind.NOTIFICATION) {
            repository.distinctValues(sheet, DataColumn.SOURCE)
        } else {
            emptyList()
        }
        filters = QueryFilters(
            fromName = carryFrom,
            fromNames = carryFromNames,
            timeFrom = carryTimeFrom,
            timeUntil = carryTimeUntil,
            newestFirst = true,
        )
        filledColumns.clear()
        if (carryFrom != null || !carryFromNames.isNullOrEmpty()) filledColumns += DataColumn.FROM
        if (carryTimeFrom != null || carryTimeUntil != null || latestExplicit) filledColumns += DataColumn.TIME
    }

    private fun filterLine(): String {
        val pieces = mutableListOf(sheet.displayName)
        filters.fromName?.let { pieces += "From = $it" }
        filters.fromNames?.let { pieces += "From in ${it.joinToString(", ")}" }
        filters.sourceApp?.let { pieces += "Source = $it" }
        filters.sourceApps?.let { pieces += "Source = ${it.joinToString(", ")}" }
        filters.messageContains?.let { pieces += "Message contains \"$it\"" }
        timeLabel?.let { pieces += "Time = $it" }
        filters.status?.let { pieces += "Status = $it" }
        filters.durationMinSec?.let { pieces += "Duration >= ${durationText(it)}" }
        filters.durationMaxSec?.let { pieces += "Duration <= ${durationText(it)}" }
        if (filters.newestFirst) pieces += "newest first"
        return "Filters: ${pieces.joinToString(" / ")}"
    }

    private fun withFilterLine(text: String): String =
        if (text.contains("Filters:")) text else "$text\n${filterLine()}"

    private fun valueAfterCue(tokens: List<String>, cues: Set<String>): String? {
        val start = tokens.indexOfFirst { it in cues }
        if (start < 0 || start == tokens.lastIndex) return null
        val stopWords = cues + index.columns.keys + index.timeWords + index.orderWords +
            index.statuses.values.flatten() + index.clearWords + index.leadIns
        val value = tokens.drop(start + 1).takeWhile { it !in stopWords }
        return value.takeIf { it.isNotEmpty() }?.joinToString(" ")
    }

    private fun resolveUnpromptedValue(tokens: List<String>): Pair<DataColumn, String>? {
        val from = findStoredValue(tokens, names)
        if (from != null && DataColumn.FROM in filledColumns) return DataColumn.FROM to from.matches.joinToString(", ")
        val source = findStoredValue(tokens, apps)
        if (source != null && DataColumn.SOURCE in filledColumns) return DataColumn.SOURCE to source.matches.joinToString(", ")
        return null
    }

    private fun findStoredValue(tokens: List<String>, values: List<String>): ValueMatch? {
        val normalized = values.map { it to normalizer.normalize(it).joinToString(" ") }
        val matches = normalized.filter { (_, value) -> value.isNotBlank() && tokens.joinToString(" ").contains(value) }
        if (matches.isEmpty()) return null
        val longest = matches.maxOf { it.second.length }
        return ValueMatch(matches.filter { it.second.length == longest }.map { it.first }, tokens.joinToString(" "))
    }

    private fun matchStoredValues(typed: String, values: List<String>): List<String> {
        val normalizedInput = normalizer.normalize(typed).joinToString(" ")
        if (normalizedInput.isBlank()) return emptyList()
        val normalizedValues = values.map { it to normalizer.normalize(it).joinToString(" ") }
        val prefix = normalizedValues.filter { (_, value) ->
            value == normalizedInput || value.startsWith("$normalizedInput ") || normalizedInput.startsWith("$value ")
        }
        val direct = normalizedValues.filter { (_, value) -> value == normalizedInput }
        if (direct.size == 1 && prefix.size == 1) return direct.map { it.first }
        if (prefix.isNotEmpty()) return prefix.map { it.first }
        val contained = normalizedValues.filter { (_, value) -> value.contains(normalizedInput) || normalizedInput.contains(value) }
        if (contained.isNotEmpty()) return contained.map { it.first }
        return normalizedValues.filter { (_, value) -> com.offlinedeviceagent.core.EditDistance.atMostOne(value, normalizedInput) }
            .map { it.first }
    }

    private fun parseDuration(tokens: List<String>): Pair<Long?, Long?>? {
        val number = tokens.firstNotNullOfOrNull { it.toLongOrNull() } ?: return null
        val unit = when {
            tokens.any { it == "hour" || it == "hours" } -> 3600L
            tokens.any { it == "minute" || it == "minutes" } -> 60L
            else -> 1L
        }
        val seconds = number * unit
        return when {
            tokens.any { it == "over" || it == "long" } -> seconds + 1 to null
            tokens.any { it == "under" } -> null to (seconds - 1).coerceAtLeast(0)
            else -> seconds to seconds
        }
    }

    private fun applyTimeChoice(choice: String) {
        val now = java.time.Instant.now().toEpochMilli()
        when (choice) {
            "today" -> {
                val start = java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault())
                    .toInstant().toEpochMilli()
                filters = filters.copy(timeFrom = start, timeUntil = now)
                timeLabel = choice
            }
            "yesterday" -> {
                val today = java.time.LocalDate.now()
                val zone = java.time.ZoneId.systemDefault()
                filters = filters.copy(
                    timeFrom = today.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
                    timeUntil = today.atStartOfDay(zone).toInstant().toEpochMilli(),
                )
                timeLabel = choice
            }
            "older" -> {
                filters = filters.copy(timeFrom = null, timeUntil = System.currentTimeMillis() - DAY_MILLIS)
                timeLabel = choice
            }
        }
    }

    private fun timeAgo(timeMillis: Long): String {
        val elapsed = (System.currentTimeMillis() - timeMillis).coerceAtLeast(0)
        val minutes = elapsed / 60_000
        return when {
            minutes < 1 -> template("timeAgoNow")
            minutes < 60 -> template("timeAgoMinutes").replace("{n}", minutes.toString())
            minutes < 1440 -> template("timeAgoHours").replace("{n}", (minutes / 60).toString())
            else -> template("timeAgoDays").replace("{n}", (minutes / 1440).toString())
        }
    }

    private fun durationText(seconds: Long): String = when {
        seconds >= 3600 -> template("durationHours").replace("{n}", (seconds / 3600).toString())
        seconds >= 60 -> template("durationMinutes").replace("{n}", (seconds / 60).toString())
        else -> template("durationSeconds").replace("{n}", seconds.toString())
    }

    private fun logDecision(stageName: String, count: Int, startedAt: Long) {
        recordDecision(
            EngineDecision(
                stage = stageName,
                matchedHeadings = initialColumns.joinToString(", ") { it.displayName },
                score = score,
                filters = filterLine().removePrefix("Filters: "),
                rowCount = count,
                elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000,
            ),
        )
    }

    private fun template(key: String): String =
        index.templates[key] ?: index.templates["notUnderstoodEdit"].orEmpty()

    private fun matchesAny(tokens: List<String>, phrases: List<List<String>>) =
        phrases.any { phrase -> tokens.containsPhrase(phrase) }

    private fun containsAnyPhrase(tokens: List<String>, phrases: List<List<String>>) =
        matchesAny(tokens, phrases)

    private fun tokensContainColumn(tokens: List<String>, column: DataColumn) =
        index.columns.any { (word, mapped) -> mapped == column && word in tokens }

    private fun List<String>.containsAny(columns: Map<String, DataColumn>, column: DataColumn) =
        columns.any { (word, mapped) -> mapped == column && word in this }

    private fun List<String>.containsPhrase(phrase: List<String>): Boolean =
        phrase.isNotEmpty() && windowed(phrase.size).any { it == phrase }

    private fun queryUnknownValueReply(): String = ""

    private fun questionTemplateTime() = template("questionHours")

    private fun logStageOne() = Unit

    private data class ValueMatch(
        val matches: List<String>,
        val input: String,
    )

    companion object {
        private const val IDLE_TIMEOUT_MILLIS = 10 * 60 * 1000L
        private const val DISPLAY_LIMIT = 3
        private const val MAX_MESSAGE_FILTER = 40
        private const val HOUR_MILLIS = 60L * 60L * 1000L
        private const val DAY_MILLIS = 24L * HOUR_MILLIS
    }
}
