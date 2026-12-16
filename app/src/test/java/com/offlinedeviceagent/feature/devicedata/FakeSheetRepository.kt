package com.offlinedeviceagent.feature.devicedata

import com.offlinedeviceagent.core.DataColumn
import com.offlinedeviceagent.core.QueryFilters
import com.offlinedeviceagent.core.SheetKind
import com.offlinedeviceagent.core.SheetRepository
import com.offlinedeviceagent.core.StoredRow
import com.offlinedeviceagent.core.ValueCount

class FakeSheetRepository : SheetRepository {
    val rowsBySheet = mutableMapOf<SheetKind, MutableList<StoredRow>>()
    var readCount = 0
        private set

    fun add(sheet: SheetKind, row: StoredRow) {
        rowsBySheet.getOrPut(sheet) { mutableListOf() }.add(row)
    }

    override fun rows(sheet: SheetKind, filters: QueryFilters, limit: Int): List<StoredRow> {
        readCount++
        return visible(sheet, filters).sortedByDescending { it.time }.take(limit)
    }

    override fun count(sheet: SheetKind, filters: QueryFilters): Int {
        readCount++
        return visible(sheet, filters).size
    }

    override fun groupCounts(sheet: SheetKind, filters: QueryFilters, column: DataColumn): List<ValueCount> {
        readCount++
        val counts = visible(sheet, filters).groupingBy { value(it, column) }.eachCount()
        return counts.filterKeys { it.isNotBlank() }.map { ValueCount(it.key, it.value) }
            .sortedByDescending { it.count }
    }

    override fun distinctValues(sheet: SheetKind, column: DataColumn): List<String> {
        readCount++
        return rowsBySheet[sheet].orEmpty().map { value(it, column) }.distinct().filter { it.isNotBlank() }
    }

    override fun totalCount(sheet: SheetKind): Int {
        readCount++
        return rowsBySheet[sheet].orEmpty().size
    }

    private fun visible(sheet: SheetKind, filters: QueryFilters): List<StoredRow> =
        rowsBySheet[sheet].orEmpty().filter { row ->
            (filters.fromName == null || row.fromName == filters.fromName) &&
                (filters.fromNames == null || row.fromName in filters.fromNames!!) &&
                (filters.sourceApp == null || row.sourceApp == filters.sourceApp) &&
                (filters.sourceApps == null || row.sourceApp in filters.sourceApps!!) &&
                (filters.messageContains == null ||
                    row.message?.contains(filters.messageContains!!, ignoreCase = true) == true) &&
                (filters.timeFrom == null || row.time >= filters.timeFrom!!) &&
                (filters.timeUntil == null || row.time < filters.timeUntil!!) &&
                (filters.status == null || row.status == filters.status) &&
                (filters.durationMinSec == null || (row.durationSec ?: 0) >= filters.durationMinSec!!) &&
                (filters.durationMaxSec == null || (row.durationSec ?: 0) <= filters.durationMaxSec!!)
        }

    private fun value(row: StoredRow, column: DataColumn): String = when (column) {
        DataColumn.TIME -> java.time.Instant.ofEpochMilli(row.time)
            .atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()
        DataColumn.FROM -> row.fromName
        DataColumn.MESSAGE -> row.message.orEmpty()
        DataColumn.SOURCE -> row.sourceApp.orEmpty()
        DataColumn.DURATION -> (row.durationSec ?: 0).toString()
        DataColumn.STATUS -> row.status.orEmpty()
    }
}
