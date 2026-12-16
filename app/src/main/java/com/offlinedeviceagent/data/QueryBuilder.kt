package com.offlinedeviceagent.data

import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import com.offlinedeviceagent.core.DataColumn
import com.offlinedeviceagent.core.QueryFilters
import com.offlinedeviceagent.core.SheetKind

object QueryBuilder {
    private val tableBySheet = mapOf(
        SheetKind.NOTIFICATION to "notification",
        SheetKind.SMS to "sms",
        SheetKind.CALL to "`call`",
    )

    private val columnByHeading = mapOf(
        DataColumn.TIME to "time",
        DataColumn.FROM to "from_name",
        DataColumn.MESSAGE to "message",
        DataColumn.SOURCE to "source_app",
        DataColumn.DURATION to "duration_sec",
        DataColumn.STATUS to "status",
    )

    fun rows(sheet: SheetKind, filters: QueryFilters, limit: Int): SupportSQLiteQuery {
        val (where, args) = conditions(sheet, filters, excludedColumn = null)
        val direction = if (filters.newestFirst) "DESC" else "ASC"
        return SimpleSQLiteQuery(
            "SELECT * FROM ${tableBySheet.getValue(sheet)}$where ORDER BY time $direction LIMIT ?",
            (args + limit).toTypedArray(),
        )
    }

    fun count(sheet: SheetKind, filters: QueryFilters): SupportSQLiteQuery {
        val (where, args) = conditions(sheet, filters, excludedColumn = null)
        return SimpleSQLiteQuery("SELECT COUNT(*) FROM ${tableBySheet.getValue(sheet)}$where", args.toTypedArray())
    }

    fun group(
        sheet: SheetKind,
        filters: QueryFilters,
        column: DataColumn,
    ): SupportSQLiteQuery {
        require(column in columnsFor(sheet))
        val (where, args) = conditions(sheet, filters, excludedColumn = column)
        val sqlColumn = when (column) {
            DataColumn.TIME -> "date(time / 1000, 'unixepoch', 'localtime')"
            else -> columnByHeading.getValue(column)
        }
        return SimpleSQLiteQuery(
            "SELECT $sqlColumn AS value, COUNT(*) AS count " +
                "FROM ${tableBySheet.getValue(sheet)}$where " +
                "GROUP BY $sqlColumn ORDER BY count DESC, value COLLATE NOCASE",
            args.toTypedArray(),
        )
    }

    private fun conditions(
        sheet: SheetKind,
        filters: QueryFilters,
        excludedColumn: DataColumn?,
    ): Pair<String, List<Any>> {
        val clauses = mutableListOf<String>()
        val args = mutableListOf<Any>()
        fun add(column: DataColumn, expression: String, value: Any) {
            if (column != excludedColumn && column in columnsFor(sheet)) {
                clauses += expression
                args += value
            }
        }

        if (filters.fromName != null) add(DataColumn.FROM, "from_name = ?", filters.fromName)
        filters.fromNames?.let { values ->
            if (DataColumn.FROM != excludedColumn && DataColumn.FROM in columnsFor(sheet)) {
                clauses += "from_name IN (${placeholders(values.size)})"
                args.addAll(values)
            }
        }
        if (filters.sourceApp != null) add(DataColumn.SOURCE, "source_app = ?", filters.sourceApp)
        filters.sourceApps?.let { values ->
            if (DataColumn.SOURCE != excludedColumn && DataColumn.SOURCE in columnsFor(sheet)) {
                clauses += "source_app IN (${placeholders(values.size)})"
                args.addAll(values)
            }
        }
        filters.messageContains?.let { add(DataColumn.MESSAGE, "message LIKE ? ESCAPE '\\'", "%${escapeLike(it)}%") }
        filters.timeFrom?.let { add(DataColumn.TIME, "time >= ?", it) }
        filters.timeUntil?.let { add(DataColumn.TIME, "time < ?", it) }
        filters.status?.let { add(DataColumn.STATUS, "status = ?", it) }
        filters.durationMinSec?.let { add(DataColumn.DURATION, "duration_sec >= ?", it) }
        filters.durationMaxSec?.let { add(DataColumn.DURATION, "duration_sec <= ?", it) }
        return if (clauses.isEmpty()) "" to args else " WHERE ${clauses.joinToString(" AND ")}" to args
    }

    private fun columnsFor(sheet: SheetKind): Set<DataColumn> = when (sheet) {
        SheetKind.NOTIFICATION -> setOf(DataColumn.TIME, DataColumn.FROM, DataColumn.MESSAGE, DataColumn.SOURCE)
        SheetKind.SMS -> setOf(DataColumn.TIME, DataColumn.FROM, DataColumn.MESSAGE)
        SheetKind.CALL -> setOf(DataColumn.TIME, DataColumn.FROM, DataColumn.DURATION, DataColumn.STATUS)
    }

    private fun escapeLike(text: String): String =
        text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

    private fun placeholders(count: Int): String {
        require(count > 0)
        return List(count) { "?" }.joinToString(", ")
    }
}
