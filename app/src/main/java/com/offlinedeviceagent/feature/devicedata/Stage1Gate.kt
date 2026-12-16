package com.offlinedeviceagent.feature.devicedata

import com.offlinedeviceagent.core.DataColumn
import com.offlinedeviceagent.core.SheetKind
import com.offlinedeviceagent.core.TextNormalizer

internal sealed interface GateResult {
    data class Start(
        val sheet: SheetKind,
        val columns: Set<DataColumn>,
        val matchedValues: Map<DataColumn, List<String>>,
        val score: Int,
    ) : GateResult

    data class NearMiss(val reply: String) : GateResult
    data class Stop(val reply: String) : GateResult
    data object NoMatch : GateResult
}

internal class Stage1Gate(
    private val index: GlobalTriggerIndex,
    private val storedValues: (SheetKind) -> Map<DataColumn, List<String>>,
    private val groups: Map<String, SourceGroup>,
) {
    fun evaluate(text: String): GateResult {
        val tokens = TextNormalizer.tokenize(text)
        val verb = index.verbs.firstOrNull { tokens.startsWith(it) } ?: return GateResult.NoMatch
        val event = index.events.firstOrNull { containsPhrase(tokens, it.words) } ?: return GateResult.NoMatch
        if (index.stopWords.any { containsPhrase(tokens, it) }) return GateResult.Stop(index.stopReply)
        val columns = index.columns[event.sheet].orEmpty()
        val matchedColumns = columns.filterKeys { word -> word in tokens }.values.toMutableSet()
        val globalWords = index.verbs.flatten().toSet() + index.stopWords.flatten() +
            index.events.flatMap { it.words } + columns.keys
        val candidateForStoredValue = tokens.any { it !in globalWords && it !in index.ignoreStoredWords }
        val values = if (candidateForStoredValue) storedValues(event.sheet) else emptyMap()
        val recognized = linkedMapOf<DataColumn, List<String>>()
        val excluded = globalWords + index.ignoreStoredWords + columns.filterValues { it == DataColumn.TIME }.keys
        values.forEach { (column, options) ->
            val matches = findPhrases(tokens, options, excluded)
            if (matches.isNotEmpty()) {
                matchedColumns += column
                recognized[column] = matches
            }
        }
        if (event.sheet == SheetKind.NOTIFICATION) {
            val matchingGroups = groups.keys.filter { group ->
                group !in excluded && containsPhrase(tokens, TextNormalizer.tokenize(group))
            }
            if (matchingGroups.isNotEmpty()) {
                matchedColumns += DataColumn.SOURCE
                recognized[DataColumn.SOURCE] = matchingGroups
            }
        }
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
        return GateResult.Start(event.sheet, matchedColumns, recognized, score)
    }

    private fun findPhrases(tokens: List<String>, values: List<String>, excluded: Set<String>): List<String> {
        val matched = values.mapNotNull { value ->
            val phrase = TextNormalizer.tokenize(value)
            if (phrase.isEmpty() || (phrase.size == 1 && phrase.single() in excluded)) return@mapNotNull null
            val exact = containsPhrase(tokens, phrase)
            val typo = !exact && value.length >= 5 && phrase.size <= tokens.size &&
                tokens.windowed(phrase.size).any { window ->
                com.offlinedeviceagent.core.EditDistance.atMostOne(
                    window.joinToString(" "),
                    phrase.joinToString(" "),
                )
            }
            value.takeIf { exact || typo }
        }
        if (matched.isEmpty()) return emptyList()
        val maxLength = matched.maxOf { TextNormalizer.tokenize(it).size }
        return matched.filter { TextNormalizer.tokenize(it).size == maxLength }
    }

    private fun List<String>.startsWith(phrase: List<String>): Boolean =
        size >= phrase.size && take(phrase.size) == phrase

    private fun containsPhrase(tokens: List<String>, phrase: List<String>): Boolean =
        phrase.isNotEmpty() && tokens.windowed(phrase.size).any { it == phrase }
}
