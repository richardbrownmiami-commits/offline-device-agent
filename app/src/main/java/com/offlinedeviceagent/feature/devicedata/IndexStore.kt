package com.offlinedeviceagent.feature.devicedata

import com.offlinedeviceagent.core.DataColumn
import com.offlinedeviceagent.core.SheetKind
import org.json.JSONArray
import org.json.JSONObject

internal data class EventWord(
    val words: List<String>,
    val sheet: SheetKind,
)

internal data class GlobalTriggerIndex(
    val verbs: List<List<String>>,
    val events: List<EventWord>,
    val columns: Map<SheetKind, Map<String, DataColumn>>,
    val stopWords: List<List<String>>,
    val stopReply: String,
    val nearMiss: String,
    val conversationFallback: String,
)

internal data class SessionIndex(
    val sheetName: String,
    val columns: Map<String, DataColumn>,
    val anyWords: List<List<String>>,
    val finishWords: List<List<String>>,
    val stopWords: List<List<String>>,
    val leadIns: List<String>,
    val clearWords: List<String>,
    val orderWords: List<String>,
    val timeWords: List<String>,
    val statuses: Map<String, List<String>>,
    val switchEvents: Map<SheetKind, List<List<String>>>,
    val groups: Map<String, SourceGroup>,
    val templates: Map<String, String>,
    val breakdownOrder: List<DataColumn>,
)

internal data class SourceGroup(
    val apps: List<String>,
    val senders: List<String>,
)

internal class IndexStore(private val readAsset: (String) -> String) {
    fun loadGlobalTriggers(): GlobalTriggerIndex {
        val source = JSONObject(readAsset("stage1.json"))
        val verbs = source.getJSONArray("verbs").strings().map(::tokenizePhrase)
        val eventsObject = source.getJSONObject("events")
        val events = buildList {
            eventsObject.keys().forEach { sheet ->
                val kind = sheetKind(sheet)
                eventsObject.getJSONArray(sheet).strings().forEach { phrase ->
                    add(EventWord(tokenizePhrase(phrase), kind))
                }
            }
        }.sortedByDescending { it.words.size }

        val columnsObject = source.getJSONObject("columns")
        val columns = buildMap {
            columnsObject.keys().forEach { sheet ->
                val kind = sheetKind(sheet)
                val columnObject = columnsObject.getJSONObject(sheet)
                val terms = buildMap {
                    columnObject.keys().forEach { column ->
                        val heading = dataColumn(column)
                        columnObject.getJSONArray(column).strings().forEach { word ->
                            put(word.lowercase(), heading)
                        }
                    }
                }
                put(kind, terms)
            }
        }
        return GlobalTriggerIndex(
            verbs = verbs,
            events = events,
            columns = columns,
            stopWords = source.getJSONArray("stopWords").strings().map(::tokenizePhrase),
            stopReply = source.getString("stopReply"),
            nearMiss = source.getString("nearMiss"),
            conversationFallback = source.getString("conversationFallback"),
        )
    }

    fun loadSession(sheet: SheetKind): SessionIndex {
        val json = JSONObject(readAsset("${sheet.assetName()}.json"))
        val columnObject = json.getJSONObject("columns")
        val columns = buildMap {
            columnObject.keys().forEach { key ->
                val column = dataColumn(key)
                columnObject.getJSONArray(key).strings().forEach { put(it.lowercase(), column) }
            }
        }
        val words = json.getJSONObject("sessionWords")
        val statuses = words.optJSONObject("statuses")?.let { statusObject ->
            buildMap {
                statusObject.keys().forEach { status ->
                    put(status, statusObject.getJSONArray(status).strings())
                }
            }
        }.orEmpty()
        val switchEvents = words.getJSONObject("switchEvents").let { switchObject ->
            buildMap {
                switchObject.keys().forEach { key ->
                    put(sheetKind(key), switchObject.getJSONArray(key).strings().map(::tokenizePhrase))
                }
            }
        }
        val groupsJson = JSONObject(readAsset("groups.json")).getJSONObject("groups")
        val groups = buildMap {
            groupsJson.keys().forEach { key ->
                val group = groupsJson.getJSONObject(key)
                put(key, SourceGroup(group.getJSONArray("apps").strings(), group.getJSONArray("senders").strings()))
            }
        }
        val templatesJson = json.getJSONObject("templates")
        val templates = buildMap {
            templatesJson.keys().forEach { put(it, templatesJson.getString(it)) }
        }
        return SessionIndex(
            sheetName = json.getString("sheet"),
            columns = columns,
            anyWords = words.getJSONArray("any").strings().map(::tokenizePhrase),
            finishWords = words.getJSONArray("finish").strings().map(::tokenizePhrase),
            stopWords = words.getJSONArray("stop").strings().map(::tokenizePhrase),
            leadIns = words.getJSONArray("leadIns").strings(),
            clearWords = words.getJSONArray("clear").strings(),
            orderWords = words.getJSONArray("order").strings(),
            timeWords = words.getJSONArray("time").strings(),
            statuses = statuses,
            switchEvents = switchEvents,
            groups = groups,
            templates = templates,
            breakdownOrder = json.getJSONArray("breakdownOrder").strings().map(::dataColumn),
        )
    }

    fun loadNormalizer(): Pair<Map<String, String>, Map<String, String>> {
        val json = JSONObject(readAsset("normalizer.json"))
        return json.getJSONObject("spellingVariants").stringMap() to
            json.getJSONObject("numberWords").stringMap()
    }

    private fun sheetKind(value: String): SheetKind = when (value.lowercase()) {
        "notification" -> SheetKind.NOTIFICATION
        "sms" -> SheetKind.SMS
        "call" -> SheetKind.CALL
        else -> error("Unknown sheet in index: $value")
    }

    private fun dataColumn(value: String): DataColumn = when (value.lowercase()) {
        "time" -> DataColumn.TIME
        "from" -> DataColumn.FROM
        "message" -> DataColumn.MESSAGE
        "source" -> DataColumn.SOURCE
        "duration" -> DataColumn.DURATION
        "status" -> DataColumn.STATUS
        else -> error("Unknown column in index: $value")
    }

    companion object {
        private fun SheetKind.assetName() = when (this) {
            SheetKind.NOTIFICATION -> "notification"
            SheetKind.SMS -> "sms"
            SheetKind.CALL -> "call"
        }

        private fun tokenizePhrase(value: String) =
            com.offlinedeviceagent.core.TextNormalizer.tokenize(value)
    }
}

private fun JSONArray.strings(): List<String> =
    (0 until length()).map { getString(it) }

private fun JSONObject.stringMap(): Map<String, String> =
    buildMap {
        keys().forEach { put(it, getString(it)) }
    }
