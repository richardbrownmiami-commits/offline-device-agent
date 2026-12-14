package com.offlinedeviceagent.core

import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

data class TimeRange(val fromMillis: Long, val untilMillis: Long)

class TimeParser(
    private val zoneId: ZoneId,
    private val clock: Clock = Clock.system(zoneId),
) {
    fun parse(tokens: List<String>): TimeRange? {
        val now = Instant.now(clock).atZone(zoneId)
        val today = now.toLocalDate()
        val joined = tokens.joinToString(" ")

        if ("today" in tokens) {
            val start = today.atStartOfDay(zoneId).toInstant()
            return range(start, now.toInstant())
        }
        if ("yesterday" in tokens) {
            val start = today.minusDays(1).atStartOfDay().atZone(zoneId)
            val end = today.atStartOfDay().atZone(zoneId)
            return TimeRange(start.toInstant().toEpochMilli(), end.toInstant().toEpochMilli())
        }
        if ("week" in tokens && "this" in tokens) {
            val start = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                .atStartOfDay().atZone(zoneId).toInstant().toEpochMilli()
            return TimeRange(start, now.toInstant().toEpochMilli())
        }

        val lastAmount = LAST_WINDOW.find(joined)
        if (lastAmount != null) {
            val amount = lastAmount.groupValues[1].toLongOrNull() ?: return null
            val unit = lastAmount.groupValues[2]
            val durationMillis = when {
                unit.startsWith("hour") -> amount * HOUR_MILLIS
                unit.startsWith("day") -> amount * DAY_MILLIS
                else -> return null
            }
            val until = now.toInstant().toEpochMilli()
            return TimeRange(until - durationMillis, until)
        }

        val ago = HOURS_AGO.find(joined)
        if (ago != null) {
            val hours = ago.groupValues[1].toLongOrNull() ?: return null
            val at = now.minusHours(hours.toLong()).toInstant().toEpochMilli()
            return TimeRange(at, at + 1)
        }
        if ("morning" in tokens) return range(today.atStartOfDay().atZone(zoneId).toInstant(), now.toInstant())
        return null
    }

    fun requestedHoursWithoutNumber(tokens: List<String>): Boolean =
        "hour" in tokens || "hours" in tokens

    private fun range(from: Instant, until: Instant) =
        TimeRange(from.toEpochMilli(), until.toEpochMilli())

    companion object {
        private const val HOUR_MILLIS = 60L * 60L * 1000L
        private const val DAY_MILLIS = 24L * HOUR_MILLIS
        private val LAST_WINDOW =
            Regex("last (\\d+) (hours?|days?)")
        private val HOURS_AGO =
            Regex("(\\d+) hours? ago")
    }
}
