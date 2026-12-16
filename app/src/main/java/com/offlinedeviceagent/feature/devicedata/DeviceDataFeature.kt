package com.offlinedeviceagent.feature.devicedata

import com.offlinedeviceagent.core.DataColumn
import com.offlinedeviceagent.core.DataRevision
import com.offlinedeviceagent.core.EngineDecision
import com.offlinedeviceagent.core.EngineProgress
import com.offlinedeviceagent.core.Feature
import com.offlinedeviceagent.core.QueryFilters
import com.offlinedeviceagent.core.Session
import com.offlinedeviceagent.core.SessionBanner
import com.offlinedeviceagent.core.SessionReply
import com.offlinedeviceagent.core.SheetKind
import com.offlinedeviceagent.core.SheetRepository
import com.offlinedeviceagent.core.Stage
import com.offlinedeviceagent.core.StartDecision
import com.offlinedeviceagent.core.TextNormalizer

class DeviceDataFeature(
    private val repository: SheetRepository,
    private val indexStore: IndexStore,
    private val recordDecision: (EngineDecision) -> Unit = {},
    private val progress: EngineProgress? = null,
) : Feature {
    private val globalIndex = indexStore.loadGlobalTriggers()
    private val groups = indexStore.loadGroups()
    private val storedValuesCache = mutableMapOf<SheetKind, Map<DataColumn, List<String>>>()
    private var storedValuesRevision = DataRevision.current()
    private val gate = Stage1Gate(globalIndex, ::storedValues, groups)

    @Synchronized
    fun invalidateStoredValueCache() {
        storedValuesCache.clear()
    }

    @Synchronized
    private fun storedValues(sheet: SheetKind): Map<DataColumn, List<String>> {
        if (storedValuesRevision != DataRevision.current()) {
            storedValuesCache.clear()
            storedValuesRevision = DataRevision.current()
        }
        return storedValuesCache.getOrPut(sheet) {
            buildMap {
                put(DataColumn.FROM, repository.distinctValues(sheet, DataColumn.FROM))
                if (sheet == SheetKind.NOTIFICATION) {
                    put(DataColumn.SOURCE, repository.distinctValues(sheet, DataColumn.SOURCE))
                }
            }
        }
    }

    override fun tryStart(text: String): StartDecision {
        progress?.onProgress(Stage.DETECT, null)
        val startedAt = System.nanoTime()
        return when (val result = gate.evaluate(text)) {
            is GateResult.Start -> {
                val session = DeviceDataSession(
                    repository = repository,
                    indexStore = indexStore,
                    sheet = result.sheet,
                    initialColumns = result.columns,
                    initialValues = result.matchedValues,
                    score = result.score,
                    recordDecision = recordDecision,
                    progress = progress,
                    storedValueLookup = ::storedValues,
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
    private val initialValues: Map<DataColumn, List<String>>,
    private val score: Int,
    private val recordDecision: (EngineDecision) -> Unit,
    private val progress: EngineProgress?,
    private val storedValueLookup: (SheetKind) -> Map<DataColumn, List<String>>,
) : Session {
    private enum class SessionStage { PROBE, EDIT, CLOSED }

    private sealed interface Question {
        data object Hours : Question
        data object Earlier : Question
        data class AskColumn(val column: DataColumn) : Question
        data class UnknownValue(val column: DataColumn, val typed: String, val values: List<String>) : Question
        data class MultipleMatches(val column: DataColumn, val typed: String, val matches: List<String>) : Question
        data class Breakdown(val column: DataColumn, val values: List<String>) : Question
    }

    private var index = indexStore.loadSession(sheet)
    private val normalizerData = indexStore.loadNormalizer()
    private val normalizer = TextNormalizer(normalizerData.first, normalizerData.second)
    private var names = storedValueLookup(sheet)[DataColumn.FROM].orEmpty()
    private var apps = storedValueLookup(sheet)[DataColumn.SOURCE].orEmpty()
    private val timeParser = com.offlinedeviceagent.core.TimeParser(java.time.ZoneId.systemDefault())
    private var filters = QueryFilters()
    private val filledColumns = linkedSetOf<DataColumn>()
    private var timeLabel: String? = null
    private var question: Question? = null
    private var stage = SessionStage.PROBE
    private var lastAnswer = ""
    private var lastActivityMillis = System.currentTimeMillis()
    private var latestExplicit = false
    private var lastCount = 0

    override val banner: SessionBanner
        get() = SessionBanner(
            sheet.displayName,
            filterLine(),
            when (stage) {
                SessionStage.PROBE -> Stage.PROBE
                SessionStage.EDIT -> Stage.EDIT
                SessionStage.CLOSED -> Stage.ANSWER
            },
        )

    fun start(text: String): String {
        progress?.onProgress(Stage.ANSWER, sheet.displayName)
        parseInitial(text)
        if (question != null) {
            stage = SessionStage.PROBE
            progress?.onProgress(Stage.PROBE, sheet.displayName)
            return withFilterLine(questionText())
        }
        return queryAndReply()
    }

    override fun handle(text: String, nowMillis: Long): SessionReply {
        if (stage == SessionStage.CLOSED) return SessionReply(lastAnswer, false)
        if (nowMillis - lastActivityMillis >= IDLE_TIMEOUT_MILLIS) {
            stage = SessionStage.CLOSED
            return SessionReply(template("idleReply"), false)
        }
        lastActivityMillis = nowMillis
        val tokens = normalizer.normalize(text)
        if (containsAnyPhrase(tokens, index.stopWords)) {
            stage = SessionStage.CLOSED
            return SessionReply(withFilterLine(template("stopReply")), false)
        }
        if (containsAnyPhrase(tokens, index.finishWords)) {
            stage = SessionStage.CLOSED
            return SessionReply(lastAnswer.ifBlank { withFilterLine(template("finishReply")) }, false)
        }

        val reply = when (stage) {
            SessionStage.PROBE -> {
                progress?.onProgress(com.offlinedeviceagent.core.Stage.PROBE, sheet.displayName)
                answerProbe(tokens)
            }
            SessionStage.EDIT -> {
                progress?.onProgress(com.offlinedeviceagent.core.Stage.EDIT, sheet.displayName)
                edit(tokens)
            }
            SessionStage.CLOSED -> lastAnswer
        }
        return SessionReply(reply, stage != SessionStage.CLOSED, if (stage != SessionStage.CLOSED) banner else null)
    }

    override fun cancel(): SessionReply {
        stage = SessionStage.CLOSED
        return SessionReply(withFilterLine(template("finishReply")), false)
    }

    private fun parseInitial(text: String) {
        val tokens = normalizer.normalize(text)
        initialValues.forEach { (column, values) ->
            val groupsFound = values.filter { it.lowercase() in index.groups }
            if (column == DataColumn.SOURCE && groupsFound.isNotEmpty()) {
                val groupApps = groupsFound.flatMap { index.groups[it.lowercase()]?.apps.orEmpty() }
                val matchingApps = apps.filter { app -> groupApps.any { app.equals(it, true) } }
                filters = filters.copy(sourceApps = matchingApps.ifEmpty { groupApps })
                filledColumns += column
            } else if (values.size == 1) {
                setFilter(column, values.single())
            } else if (values.isNotEmpty()) {
                val typed = values.firstOrNull { value ->
                    val phrase = normalizer.normalize(value)
                    phrase.isNotEmpty() && tokens.windowed(phrase.size).any { it == phrase }
                } ?: values.first()
                question = Question.MultipleMatches(column, typed, values)
            }
        }
        if (question != null) return
        filters = filters.copy(newestFirst = true)
        initialColumns.sortedBy { columnDefinition(it).breakdownOrder ?: Int.MAX_VALUE }.forEach { column ->
            if (column !in filledColumns) parseInitialColumn(column, tokens)
            if (question != null) return
        }
    }

    private fun parseInitialColumn(column: DataColumn, tokens: List<String>) {
        val definition = columnDefinition(column)
        val cueHit = tokens.any { it in definition.cueWords }
        when (definition.valueSource) {
            "timeWindows" -> {
                val orderHit = tokens.any { it in index.orderWords }
                if (orderHit) {
                    latestExplicit = true
                    filledColumns += column
                }
                val range = timeParser.parse(tokens)
                if (range != null) {
                    filters = filters.copy(timeFrom = range.fromMillis, timeUntil = range.untilMillis)
                    timeLabel = describeTime(tokens)
                    filledColumns += column
                } else if (cueHit && !orderHit) {
                    if (timeParser.requestedHoursWithoutNumber(tokens)) question = Question.Hours
                    else question = Question.AskColumn(column)
                }
            }
            "stored" -> if (cueHit) {
                val raw = valueAfterCue(tokens, definition.cueWords.toSet())
                if (raw.isNullOrBlank()) askColumnOrChooseSingle(column) else applyTypedValue(column, raw)
            }
            "statusList" -> {
                val value = index.statuses.entries.firstOrNull { (_, aliases) -> tokens.any { it in aliases } }?.key
                if (value != null) setFilter(column, value)
                else if (cueHit) askColumnOrChooseSingle(column)
            }
            "freeText" -> if (cueHit) {
                val raw = valueAfterCue(tokens, definition.cueWords.toSet())
                if (raw.isNullOrBlank()) question = Question.AskColumn(column) else setFilter(column, raw)
            }
            "numberRange" -> if (cueHit) {
                val range = parseDuration(tokens)
                if (range == null) question = Question.AskColumn(column) else {
                    setRangeFilter(column, range.first, range.second)
                }
            }
            else -> error("Unknown value source ${definition.valueSource} for ${definition.id}")
        }
    }

    private fun answerProbe(tokens: List<String>): String {
        val pending = question
        if (pending == null) {
            val potential = resolveUnpromptedValue(tokens)
            if (potential != null) {
                question = Question.AskColumn(potential.first)
                return withFilterLine(questionText())
            }
            return withFilterLine(template("notUnderstoodEdit"))
        }

        when (pending) {
            Question.Hours -> {
                val amount = tokens.firstNotNullOfOrNull { it.toLongOrNull() }
                if (amount == null || amount <= 0) {
                    return withFilterLine(
                        template("notUnderstoodQuestion").replace("{question}", columnDefinition(DataColumn.TIME).question),
                    )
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
            is Question.AskColumn -> return answerValueQuestion(pending.column, tokens)
            is Question.UnknownValue -> return answerTypedValue(pending.column, tokens)
            is Question.MultipleMatches -> return answerMultipleMatches(pending, tokens)
            is Question.Breakdown -> return answerBreakdown(pending, tokens)
        }
        return queryAndReply()
    }

    private fun answerValueQuestion(column: DataColumn, tokens: List<String>): String {
        if (matchesAny(tokens, index.anyWords)) {
            question = null
            clearFilter(column)
            return queryAndReply()
        }
        val typed = tokens.joinToString(" ")
        return applyQuestionValue(column, typed, tokens)
    }

    private fun answerTypedValue(column: DataColumn, tokens: List<String>): String {
        if (matchesAny(tokens, index.anyWords)) {
            clearFilter(column)
            question = null
            return queryAndReply()
        }
        return applyQuestionValue(column, tokens.joinToString(" "), tokens)
    }

    private fun answerMultipleMatches(pending: Question.MultipleMatches, tokens: List<String>): String {
        if (matchesAny(tokens, index.anyWords)) {
            clearFilter(pending.column)
            question = null
            return queryAndReply()
        }
        val answer = tokens.joinToString(" ")
        val matching = pending.matches.filter { normalizer.normalize(it).joinToString(" ") == answer }
            .ifEmpty { matchStoredValues(answer, pending.matches) }
        if (matching.size == 1) {
            setFilter(pending.column, matching.single())
            question = null
            return queryAndReply()
        }
        if (matching.size > 1) {
            question = pending.copy(typed = answer, matches = matching)
            return withFilterLine(questionText())
        }
        question = Question.UnknownValue(pending.column, answer, pending.matches)
        return withFilterLine(questionText())
    }

    private fun applyQuestionValue(column: DataColumn, typed: String, tokens: List<String>): String {
        if (column == DataColumn.SOURCE) {
            val group = index.groups[typed.lowercase()]
            if (group != null) {
                val matchingApps = apps.filter { app -> group.apps.any { app.equals(it, true) } }
                filters = filters.copy(sourceApps = matchingApps.ifEmpty { group.apps })
                filledColumns += column
                question = null
                return queryAndReply()
            }
        }
        val values = storedValuesFor(column)
        val candidates = matchStoredValues(typed, values)
        if (candidates.size > 1) {
            question = Question.MultipleMatches(column, typed, candidates)
            return withFilterLine(questionText())
        }
        if (candidates.size == 1) {
            setFilter(column, candidates.single())
            question = null
            return queryAndReply()
        }
        when (columnDefinition(column).filterType) {
            "contains" -> if (typed.isNotBlank()) {
                setFilter(column, typed)
                question = null
                return queryAndReply()
            }
            "range" -> parseDuration(tokens)?.let { (min, max) ->
                setRangeFilter(column, min, max)
                question = null
                return queryAndReply()
            }
            "window" -> timeParser.parse(tokens)?.let { range ->
                setFilter(column, typed)
                timeLabel = typed
                question = null
                return queryAndReply()
            }
            "equals" -> if (columnDefinition(column).valueSource == "statusList") {
                val status = index.statuses.entries.firstOrNull { (_, aliases) -> tokens.any { it in aliases } }?.key
                if (status != null) {
                    setFilter(column, status)
                    question = null
                    return queryAndReply()
                }
            }
            else -> error("Unknown filter type ${columnDefinition(column).filterType}")
        }
        question = Question.UnknownValue(column, typed, values)
        return withFilterLine(questionText())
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
            question = Question.MultipleMatches(pending.column, typed, matches)
            return withFilterLine(questionText())
        }
        return withFilterLine(template("notUnderstoodQuestion").replace("{question}", questionText()))
    }

    private fun edit(tokens: List<String>): String {
        val switch = index.switchEvents.entries.firstNotNullOfOrNull { (target, aliases) ->
            aliases.firstOrNull { tokens.containsPhrase(it) }?.let { target }
        }
        if (switch != null && tokens.any { it in index.leadIns }) {
            switchSheet(switch)
            return queryAndReply()
        }

        if (tokens.any { it in index.orderWords }) {
            latestExplicit = true
            filters = filters.copy(newestFirst = true)
            filledColumns += DataColumn.TIME
            return queryAndReply()
        }

        val clearColumn = if (matchesAny(tokens, index.anyWords) || tokens.any { it in index.clearWords }) {
            mentionedColumn(tokens)
        } else {
            null
        }
        if (clearColumn != null) {
            clearFilter(clearColumn)
            return queryAndReply()
        }

        val status = index.statuses.entries.firstOrNull { (_, aliases) -> tokens.any { it in aliases } }?.key
        if (status != null) {
            setFilter(DataColumn.STATUS, status)
            return queryAndReply()
        }
        val group = if (index.definitions.containsKey(DataColumn.SOURCE)) {
            index.groups.entries.firstOrNull { (name, _) -> name in tokens }?.value
        } else {
            null
        }
        if (group != null) {
            val matchingApps = apps.filter { app -> group.apps.any { app.equals(it, true) } }
            filters = filters.copy(sourceApps = matchingApps.ifEmpty { group.apps })
            filledColumns += DataColumn.SOURCE
            return queryAndReply()
        }
        val time = timeParser.parse(tokens)
        if (time != null) {
            filters = filters.copy(timeFrom = time.fromMillis, timeUntil = time.untilMillis)
            timeLabel = describeTime(tokens)
            filledColumns += DataColumn.TIME
            return queryAndReply()
        }

        val fromMatch = findStoredValue(tokens, names)
        if (fromMatch != null) {
            return applyEditMatch(DataColumn.FROM, fromMatch)
        }
        val appMatch = findStoredValue(tokens, apps)
        if (appMatch != null) {
            return applyEditMatch(DataColumn.SOURCE, appMatch)
        }

        if (tokens.any { it in columnDefinition(DataColumn.MESSAGE).cueWords }) {
            val message = valueAfterCue(tokens, columnDefinition(DataColumn.MESSAGE).cueWords.toSet())
            if (!message.isNullOrBlank()) {
                filters = filters.copy(messageContains = message.take(MAX_MESSAGE_FILTER))
                filledColumns += DataColumn.MESSAGE
                return queryAndReply()
            }
        }
        if (index.definitions.containsKey(DataColumn.DURATION)) {
            parseDuration(tokens)?.let { (min, max) ->
                filters = filters.copy(durationMinSec = min, durationMaxSec = max)
                filledColumns += DataColumn.DURATION
                return queryAndReply()
            }
        }
        val requestedColumn = mentionedColumn(tokens)
        if (requestedColumn != null && requestedColumn !in filledColumns) {
            if (columnDefinition(requestedColumn).valueSource == "stored" ||
                columnDefinition(requestedColumn).valueSource == "statusList"
            ) {
                askColumnOrChooseSingle(requestedColumn)
                if (question == null) return queryAndReply()
            } else {
                question = Question.AskColumn(requestedColumn)
            }
            stage = SessionStage.PROBE
            return withFilterLine(questionText())
        }
        return withFilterLine(template("notUnderstoodEdit"))
    }

    private fun mentionedColumn(tokens: List<String>): DataColumn? =
        index.definitions.entries.firstOrNull { (_, definition) ->
            (definition.referenceWords + definition.cueWords + definition.id + definition.heading)
                .any { reference -> tokens.containsPhrase(TextNormalizer.tokenize(reference)) }
        }?.key

    private fun applyEditMatch(column: DataColumn, match: ValueMatch): String {
        if (match.matches.size > 1) {
            question = Question.MultipleMatches(column, match.input, match.matches)
            stage = SessionStage.PROBE
            return withFilterLine(questionText())
        }
        setFilter(column, match.matches.single())
        return queryAndReply()
    }

    private fun queryAndReply(): String {
        progress?.onProgress(Stage.ANSWER, sheet.displayName)
        val startedAt = System.nanoTime()
        question = null
        names = storedValueLookup(sheet)[DataColumn.FROM].orEmpty()
        apps = storedValueLookup(sheet)[DataColumn.SOURCE].orEmpty()
        lastCount = repository.count(sheet, filters)
        val rows = repository.rows(sheet, filters, DISPLAY_LIMIT)
        val stageName = if (stage == SessionStage.EDIT) "Stage 4" else "Stage 2"

        if (lastCount == 0) {
            val hasTime = filters.timeFrom != null || filters.timeUntil != null
            if (hasTime) {
                question = Question.Earlier
                stage = SessionStage.PROBE
                val reply = template("noRowsTime")
                    .replace("{status}", filters.status.orEmpty())
                    .replace("{sheet}", sheet.displayName.lowercase())
                    .replace("{from}", filters.fromName?.let { "from $it" }.orEmpty())
                    .replace("{time}", timeLabel?.let { " $it" } ?: "")
                logDecision(stageName, lastCount, startedAt)
                return withFilterLine(reply)
            }
            question = Question.Breakdown(DataColumn.FROM, names)
            stage = SessionStage.PROBE
            logDecision(stageName, lastCount, startedAt)
            return withFilterLine(
                template("noRows").replace("{filters}", filterLine().removePrefix("Filters: ")),
            )
        }

        if (lastCount > DISPLAY_LIMIT) {
            val breakdown = findBreakdown()
            if (breakdown != null) {
                question = Question.Breakdown(breakdown.first, breakdown.second)
                stage = SessionStage.PROBE
                val body = renderRows(rows, lastCount, includeFooter = false)
                val values = formatBreakdownCounts(breakdown.first)
                val prompt = breakdownTemplate(breakdown.first).replace("{values}", values)
                    .replace("{sheet}", sheet.displayName.lowercase())
                    .replace("{askStatus}", template("askStatus"))
                logDecision(stageName, lastCount, startedAt)
                return withFilterLine("$body\n$prompt")
            }
        }

        stage = SessionStage.EDIT
        progress?.onProgress(com.offlinedeviceagent.core.Stage.EDIT, sheet.displayName)
        val answer = renderRows(rows, lastCount, includeFooter = true)
        lastAnswer = withFilterLine(answer)
        logDecision(stageName, lastCount, startedAt)
        return lastAnswer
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
            val counts = breakdownCounts(column)
            if (counts.size >= 2) return column to counts.map { it.value }
        }
        return null
    }

    private fun breakdownTemplate(column: DataColumn): String {
        return columnDefinition(column).breakdownTemplate
    }

    private fun questionText(): String = when (val current = question) {
        Question.Hours -> columnDefinition(DataColumn.TIME).question
        Question.Earlier -> template("notRowsTimeQuestion")
        is Question.AskColumn -> askColumnText(current.column)
        is Question.UnknownValue -> unknownValueReply(current.column, current.typed, current.values)
        is Question.MultipleMatches -> columnDefinition(current.column).multipleTemplate
            .replace("{matches}", displayTyped(current.typed))
            .replace("{values}", current.matches.joinToString(", "))
        is Question.Breakdown -> breakdownTemplate(current.column)
            .replace("{values}", formatBreakdownCounts(current.column))
            .replace("{sheet}", sheet.displayName.lowercase())
            .replace("{askStatus}", template("askStatus"))
        null -> template("notUnderstoodEdit")
    }

    private fun askColumnText(column: DataColumn): String {
        val definition = columnDefinition(column)
        if (definition.valueSource == "freeText" || definition.valueSource == "numberRange" ||
            definition.valueSource == "timeWindows"
        ) return definition.question
        val counts = repository.groupCounts(sheet, filters, column)
        val top = counts.take(3).joinToString(", ") { "${it.value} (${it.count})" }
        val remainder = counts.size - 3
        val suggestions = buildString {
            append(top)
            if (remainder > 0) append(", +$remainder more")
        }.ifBlank { "any" }
        return definition.askTemplate
            .replace("{values}", suggestions)
            .replace("{question}", definition.question)
            .replace("{askStatus}", template("askStatus"))
    }

    private fun askColumnOrChooseSingle(column: DataColumn) {
        val counts = repository.groupCounts(sheet, filters, column)
        if (counts.size == 1) {
            setFilter(column, counts.single().value)
        } else {
            question = Question.AskColumn(column)
        }
    }

    private fun formatBreakdownCounts(column: DataColumn): String {
        val counts = breakdownCounts(column)
        val top = counts.take(3).joinToString(", ") { "${it.value} ${it.count}" }
        val remainder = counts.size - 3
        return if (remainder > 0) "$top, +$remainder more" else top
    }

    private fun breakdownCounts(column: DataColumn): List<com.offlinedeviceagent.core.ValueCount> {
        val counts = repository.groupCounts(sheet, filters, column)
        if (column != DataColumn.TIME) return counts
        val today = java.time.LocalDate.now()
        val totals = mutableMapOf<String, Int>()
        counts.forEach { count ->
            val date = try {
                java.time.LocalDate.parse(count.value)
            } catch (_: java.time.format.DateTimeParseException) {
                null
            }
            val label = when (date) {
                today -> "today"
                today.minusDays(1) -> "yesterday"
                null -> count.value
                else -> "older"
            }
            totals[label] = (totals[label] ?: 0) + count.count
        }
        return listOf("today", "yesterday", "older")
            .mapNotNull { label -> totals[label]?.let { com.offlinedeviceagent.core.ValueCount(label, it) } }
    }

    private fun unknownValueReply(column: DataColumn, value: String, values: List<String>): String =
        columnDefinition(column).unknownTemplate
            .replace("{value}", displayTyped(value))
            .replace("{sheet}", sheet.displayName.lowercase())
            .replace("{heading}", columnDefinition(column).heading.lowercase())
            .replace("{values}", values.take(20).joinToString(", ").ifBlank { "none" })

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
        val values = storedValuesFor(column)
        val matches = matchStoredValues(typed, values)
        when {
            matches.size == 1 -> setFilter(column, matches.single())
            matches.size > 1 -> question = Question.MultipleMatches(column, typed, matches)
            else -> question = Question.UnknownValue(column, typed, values)
        }
    }

    private fun storedValuesFor(column: DataColumn): List<String> = when (column) {
        DataColumn.FROM -> names
        DataColumn.SOURCE -> apps
        DataColumn.STATUS -> index.statuses.keys.toList()
        else -> emptyList()
    }

    private fun columnDefinition(column: DataColumn): ColumnDefinition =
        index.definitions[column] ?: error("Missing ${column.displayName} definition for ${sheet.displayName}")

    private fun displayTyped(value: String): String =
        value.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

    private fun setFilter(column: DataColumn, value: String) {
        when (columnDefinition(column).filterType) {
            "equals" -> setEqualsFilter(column, value)
            "contains" -> setContainsFilter(value)
            "window" -> setWindowFilter(value)
            "range" -> parseDuration(TextNormalizer.tokenize(value))?.let {
                setRangeFilter(column, it.first, it.second)
            }
            else -> error("Unknown filter type ${columnDefinition(column).filterType}")
        }
        filledColumns += column
    }

    private fun setContainsFilter(value: String) {
        filters = filters.copy(messageContains = value.take(MAX_MESSAGE_FILTER))
    }

    private fun setWindowFilter(value: String) {
        timeParser.parse(TextNormalizer.tokenize(value))?.let { range ->
            filters = filters.copy(timeFrom = range.fromMillis, timeUntil = range.untilMillis)
        }
    }

    private fun clearFilter(column: DataColumn) {
        filters = filters.clear(column)
        if (column == DataColumn.TIME) {
            timeLabel = null
            latestExplicit = false
        }
        filledColumns.remove(column)
    }

    private fun setEqualsFilter(column: DataColumn, value: String) {
        filters = when (columnDefinition(column).id) {
            "from" -> filters.copy(fromName = value, fromNames = null)
            "source" -> filters.copy(sourceApp = value, sourceApps = null)
            "status" -> filters.copy(status = value)
            else -> error("No equals filter mapping for ${columnDefinition(column).id}")
        }
    }

    private fun setRangeFilter(column: DataColumn, min: Long?, max: Long?) {
        require(columnDefinition(column).filterType == "range")
        filters = filters.copy(durationMinSec = min, durationMaxSec = max)
        filledColumns += column
    }

    private fun switchSheet(nextSheet: SheetKind) {
        val carryTimeFrom = filters.timeFrom
        val carryTimeUntil = filters.timeUntil
        val carryFrom = filters.fromName
        val carryFromNames = filters.fromNames
        val carryTimeLabel = timeLabel
        sheet = nextSheet
        index = indexStore.loadSession(sheet)
        names = storedValueLookup(sheet)[DataColumn.FROM].orEmpty()
        apps = storedValueLookup(sheet)[DataColumn.SOURCE].orEmpty()
        filters = QueryFilters(
            fromName = carryFrom,
            fromNames = carryFromNames,
            timeFrom = carryTimeFrom,
            timeUntil = carryTimeUntil,
            newestFirst = true,
        )
        timeLabel = carryTimeLabel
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
        val start = tokens.indexOfLast { it in cues }
        if (start < 0 || start == tokens.lastIndex) return null
        val columnWords = index.definitions.values.flatMap { it.referenceWords + it.cueWords }
            .flatMap { TextNormalizer.tokenize(it) }
        val stopWords = cues + columnWords + index.timeWords + index.orderWords +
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
        val normalized = values.map { it to normalizer.normalize(it) }
        val found = mutableListOf<Pair<String, List<String>>>()
        tokens.indices.forEach { start ->
            normalized.forEach { (stored, phrase) ->
                if (phrase.isNotEmpty()) {
                    val exact = tokens.size >= start + phrase.size && tokens.subList(start, start + phrase.size) == phrase
                    val token = tokens[start]
                    val prefix = phrase.size == 1 && token.length >= 3 && phrase.single().startsWith(token)
                    val typo = phrase.size == 1 && phrase.single().length >= 5 && token.length >= 5 &&
                        com.offlinedeviceagent.core.EditDistance.atMostOne(token, phrase.single())
                    if (exact || prefix || typo) {
                        val typed = if (exact) phrase.joinToString(" ") else token
                        found += typed to listOf(stored)
                    }
                }
            }
        }
        if (found.isEmpty()) return null
        val longestInput = found.maxOf { it.first.length }
        val selected = found.filter { it.first.length == longestInput }
        return ValueMatch(selected.flatMap { it.second }.distinct(), selected.first().first)
    }

    private fun matchStoredValues(typed: String, values: List<String>): List<String> {
        val normalizedInput = normalizer.normalize(typed).joinToString(" ")
        if (normalizedInput.isBlank()) return emptyList()
        val normalizedValues = values.map { it to normalizer.normalize(it).joinToString(" ") }
        val prefix = normalizedValues.filter { (_, value) ->
            value.startsWith(normalizedInput) || normalizedInput.startsWith(value)
        }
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

    private fun describeTime(tokens: List<String>): String {
        val text = tokens.joinToString(" ")
        return when {
            "today" in tokens -> "today"
            "yesterday" in tokens -> "yesterday"
            tokens.containsAll(listOf("this", "week")) -> "this week"
            "morning" in tokens -> "since morning"
            else -> Regex("(?:last \\d+ (?:hours?|days?)|\\d+ hours? ago)")
                .find(text)?.value ?: text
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
