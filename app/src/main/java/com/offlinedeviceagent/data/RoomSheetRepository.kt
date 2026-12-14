package com.offlinedeviceagent.data

import com.offlinedeviceagent.core.DataColumn
import com.offlinedeviceagent.core.QueryFilters
import com.offlinedeviceagent.core.SheetKind
import com.offlinedeviceagent.core.SheetRepository
import com.offlinedeviceagent.core.StoredRow
import com.offlinedeviceagent.core.ValueCount
import kotlinx.coroutines.runBlocking

class RoomSheetRepository(
    private val dao: DeviceDao,
) : SheetRepository {
    override fun rows(sheet: SheetKind, filters: QueryFilters, limit: Int): List<StoredRow> =
        runBlocking {
            when (sheet) {
                SheetKind.NOTIFICATION -> dao.notificationRows(QueryBuilder.rows(sheet, filters, limit)).map { it.asRow() }
                SheetKind.SMS -> dao.smsRows(QueryBuilder.rows(sheet, filters, limit)).map { it.asRow() }
                SheetKind.CALL -> dao.callRows(QueryBuilder.rows(sheet, filters, limit)).map { it.asRow() }
            }
        }

    override fun count(sheet: SheetKind, filters: QueryFilters): Int =
        runBlocking { dao.count(QueryBuilder.count(sheet, filters)) }

    override fun groupCounts(
        sheet: SheetKind,
        filters: QueryFilters,
        column: DataColumn,
    ): List<ValueCount> = runBlocking {
        dao.groupedValues(QueryBuilder.group(sheet, filters, column)).map { ValueCount(it.value, it.count) }
    }

    override fun distinctValues(sheet: SheetKind, column: DataColumn): List<String> =
        groupCounts(sheet, QueryFilters(), column).map { it.value }

    override fun totalCount(sheet: SheetKind): Int = count(sheet, QueryFilters())
}
