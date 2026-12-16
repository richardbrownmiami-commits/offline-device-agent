package com.offlinedeviceagent.core

interface Feature {
    fun tryStart(text: String): StartDecision
}

enum class Stage { DETECT, PROBE, ANSWER, EDIT }

fun Stage.label(): String = when (this) {
    Stage.DETECT -> "Detect"
    Stage.PROBE -> "Probe"
    Stage.ANSWER -> "Answer"
    Stage.EDIT -> "Edit"
}

interface EngineProgress {
    fun onProgress(stage: Stage, sheetName: String?)
}

sealed interface StartDecision {
    data class Started(val session: Session, val firstReply: String) : StartDecision
    data class NearMiss(val helpReply: String) : StartDecision
    data object NoMatch : StartDecision
}

interface Session {
    val banner: SessionBanner
    fun handle(text: String, nowMillis: Long = System.currentTimeMillis()): SessionReply
    fun cancel(): SessionReply
}

data class SessionBanner(
    val sheetName: String,
    val activeFilters: String,
    val stage: Stage = Stage.DETECT,
)

data class SessionReply(
    val text: String,
    val active: Boolean,
    val banner: SessionBanner? = null,
)

data class RouteResult(
    val text: String,
    val banner: SessionBanner?,
)
