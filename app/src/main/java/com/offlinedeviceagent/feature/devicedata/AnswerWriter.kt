package com.offlinedeviceagent.feature.devicedata

import com.offlinedeviceagent.core.DataColumn
import com.offlinedeviceagent.core.Reply
import com.offlinedeviceagent.core.ReplyBreakdown
import com.offlinedeviceagent.core.ReplyRow
import com.offlinedeviceagent.core.SheetKind
import com.offlinedeviceagent.core.StoredRow
import com.offlinedeviceagent.core.ValueCount

internal class AnswerWriter(
    private val formatTime: (Long) -> String,
    private val formatDuration: (Long) -> String,
) {
    fun data(
        sheet: SheetKind,
        header: String,
        rows: List<StoredRow>,
        breakdown: ReplyBreakdown?,
        filters: List<String>,
        question: String?,
        footer: String?,
        plainText: String,
    ): Reply.Data = Reply.Data(
        header = header,
        rows = rows.map { row ->
            ReplyRow(
                time = formatTime(row.time),
                from = row.fromName,
                message = if (sheet == SheetKind.CALL) formatDuration(row.durationSec ?: 0L) else row.message.orEmpty(),
                tag = if (sheet == SheetKind.NOTIFICATION) row.sourceApp else row.status,
            )
        },
        breakdown = breakdown,
        filters = filters,
        question = question,
        footer = footer,
        plainText = plainText,
    )
}
