package com.offlinedeviceagent.core

interface Feature {
    fun tryStart(text: String): StartDecision
}

sealed interface StartDecision {
    data class Started(val session: Session, val firstReply: String) : StartDecision
    data class NearMiss(val helpReply: String) : StartDecision
    data object NoMatch : StartDecision
}

interface Session {
    val banner: SessionBanner
    val lastReply: Reply
    fun handle(text: String, nowMillis: Long = System.currentTimeMillis()): SessionReply
    fun cancel(): SessionReply
}

data class SessionBanner(
    val sheetName: String,
    val activeFilters: String,
)

data class SessionReply(
    val text: String,
    val active: Boolean,
    val banner: SessionBanner? = null,
    val reply: Reply = Reply.Text(text),
)

data class RouteResult(
    val text: String,
    val banner: SessionBanner?,
    val reply: Reply = Reply.Text(text),
)
