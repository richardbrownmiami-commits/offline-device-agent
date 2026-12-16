package com.offlinedeviceagent.ui

sealed interface Reply {
    fun toPlainText(): String

    data class Text(val text: String) : Reply {
        override fun toPlainText() = text
    }

    data class Data(
        val header: String,
        val rows: List<String>,
        val breakdownTitle: String? = null,
        val breakdown: List<Pair<String, Int>> = emptyList(),
        val question: String? = null,
        val filters: List<String> = emptyList(),
        val footer: String? = null,
        private val rawText: String? = null,
    ) : Reply {
        override fun toPlainText(): String = rawText ?: buildList {
            add(header)
            addAll(rows)
            breakdownTitle?.let { add(it) }
            if (breakdown.isNotEmpty()) add(breakdown.joinToString(", ") { "${it.first} ${it.second}" })
            question?.let { add(it) }
            if (filters.isNotEmpty()) add("Filters: ${filters.joinToString(" / ")}")
            footer?.let { add(it) }
        }.joinToString("\n")
    }

    data class Notice(val kind: Kind, val text: String) : Reply {
        enum class Kind { INFO, WARNING, ERROR }
        override fun toPlainText() = text
    }
}
