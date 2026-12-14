package com.offlinedeviceagent.core

sealed interface Reply {
    fun toPlainText(): String

    data class Text(val text: String) : Reply {
        override fun toPlainText(): String = text
    }

    data class Data(
        val header: String,
        val rows: List<ReplyRow>,
        val breakdown: ReplyBreakdown? = null,
        val filters: List<String>,
        val question: String? = null,
        val footer: String? = null,
        val plainText: String,
    ) : Reply {
        override fun toPlainText(): String = plainText
    }

    data class Notice(val kind: Kind, val text: String) : Reply {
        enum class Kind { Info, Warning, Blocked }
        override fun toPlainText(): String = text
    }
}

data class ReplyRow(
    val time: String,
    val from: String,
    val message: String,
    val tag: String?,
)

data class ReplyBreakdown(
    val label: String,
    val values: List<ValueCount>,
)

enum class Stage {
    Detect,
    Probe,
    Answer,
    Edit,
}

fun interface EngineProgress {
    fun stage(stage: Stage, detail: String? = null)
}

object NoOpEngineProgress : EngineProgress {
    override fun stage(stage: Stage, detail: String?) = Unit
}
