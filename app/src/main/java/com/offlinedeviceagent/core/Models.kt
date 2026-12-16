package com.offlinedeviceagent.core

enum class SheetKind(val displayName: String) {
    NOTIFICATION("Notification"),
    SMS("SMS"),
    CALL("Call"),
}

enum class DataColumn(val displayName: String) {
    TIME("Time"),
    FROM("From"),
    MESSAGE("Message"),
    SOURCE("Source/App"),
    DURATION("Duration"),
    STATUS("Status"),
}

data class QueryFilters(
    val fromName: String? = null,
    val fromNames: List<String>? = null,
    val sourceApp: String? = null,
    val sourceApps: List<String>? = null,
    val messageContains: String? = null,
    val timeFrom: Long? = null,
    val timeUntil: Long? = null,
    val status: String? = null,
    val durationMinSec: Long? = null,
    val durationMaxSec: Long? = null,
    val newestFirst: Boolean = true,
) {
    fun activeDescription(sheet: SheetKind): String {
        val values = mutableListOf(sheet.displayName)
        fromName?.let { values += "From = $it" }
        fromNames?.let { values += "From in ${it.joinToString(", ")}" }
        sourceApp?.let { values += "Source = $it" }
        sourceApps?.let { values += "Source in ${it.joinToString(", ")}" }
        messageContains?.let { values += "Message contains \"$it\"" }
        if (timeFrom != null || timeUntil != null) values += "Time = selected range"
        status?.let { values += "Status = $it" }
        if (durationMinSec != null || durationMaxSec != null) values += "Duration = selected range"
        if (newestFirst) values += "newest first"
        return values.joinToString(" / ")
    }

    fun clear(column: DataColumn): QueryFilters = when (column) {
        DataColumn.TIME -> copy(timeFrom = null, timeUntil = null)
        DataColumn.FROM -> copy(fromName = null, fromNames = null)
        DataColumn.MESSAGE -> copy(messageContains = null)
        DataColumn.SOURCE -> copy(sourceApp = null, sourceApps = null)
        DataColumn.DURATION -> copy(durationMinSec = null, durationMaxSec = null)
        DataColumn.STATUS -> copy(status = null)
    }
}

data class StoredRow(
    val id: Long,
    val time: Long,
    val fromName: String,
    val message: String? = null,
    val sourceApp: String? = null,
    val durationSec: Long? = null,
    val status: String? = null,
)

data class ValueCount(val value: String, val count: Int)

interface SheetRepository {
    fun rows(sheet: SheetKind, filters: QueryFilters, limit: Int = 3): List<StoredRow>
    fun count(sheet: SheetKind, filters: QueryFilters): Int
    fun groupCounts(sheet: SheetKind, filters: QueryFilters, column: DataColumn): List<ValueCount>
    fun distinctValues(sheet: SheetKind, column: DataColumn): List<String>
    fun totalCount(sheet: SheetKind): Int
}

data class EngineDecision(
    val stage: String,
    val matchedHeadings: String,
    val score: Int,
    val filters: String,
    val rowCount: Int,
    val elapsedMillis: Long,
)

object DataRevision {
    private val revision = java.util.concurrent.atomic.AtomicLong(0)
    fun current(): Long = revision.get()
    fun changed() {
        revision.incrementAndGet()
    }
}
