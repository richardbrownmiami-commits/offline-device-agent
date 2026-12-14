package com.offlinedeviceagent.feature.devicedata

import com.offlinedeviceagent.core.DataColumn
import com.offlinedeviceagent.core.SheetKind
import com.offlinedeviceagent.core.TextNormalizer

internal sealed interface GateResult {
    data class Start(
        val sheet: SheetKind,
        val columns: Set<DataColumn>,
        val score: Int,
    ) : GateResult

    data class NearMiss(val reply: String) : GateResult
    data class Stop(val reply: String) : GateResult
    data object NoMatch : GateResult
}

internal class Stage1Gate(
    private val index: GlobalTriggerIndex,
) {
    fun evaluate(text: String): GateResult {
        val tokens = TextNormalizer.tokenize(text)
        val verb = index.verbs.firstOrNull { tokens.startsWith(it) } ?: return GateResult.NoMatch
        val event = index.events.firstOrNull { containsPhrase(tokens, it.words) } ?: return GateResult.NoMatch
        if (index.stopWords.any { containsPhrase(tokens, it) }) return GateResult.Stop(index.stopReply)
        val columns = index.columns[event.sheet].orEmpty()
        val matchedColumns = columns.filterKeys { word -> word in tokens }.values.toSet()
        val score = (30 + 30 + 30 * matchedColumns.size).coerceAtMost(100)
        if (matchedColumns.isEmpty()) {
            return GateResult.NearMiss(
                index.nearMiss
                    .replace("{sheet}", event.sheet.displayName)
                    .replace("{columns}", columns.values.distinct().joinToString(", ") { it.displayName }),
            )
        }
        if (score < 90) return GateResult.NoMatch
        if (index.stopWords.any { containsPhrase(tokens, it) }) return GateResult.Stop(index.stopReply)
        return GateResult.Start(event.sheet, matchedColumns, score)
    }

    private fun List<String>.startsWith(phrase: List<String>): Boolean =
        size >= phrase.size && take(phrase.size) == phrase

    private fun containsPhrase(tokens: List<String>, phrase: List<String>): Boolean =
        phrase.isNotEmpty() && tokens.windowed(phrase.size).any { it == phrase }
}
