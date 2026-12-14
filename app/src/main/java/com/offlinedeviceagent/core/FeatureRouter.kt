package com.offlinedeviceagent.core

class FeatureRouter(
    private val features: List<Feature>,
    private val fallback: ConversationFallback,
    private val progress: EngineProgress = NoOpEngineProgress,
) {
    private var activeSession: Session? = null

    fun hasActiveSession(): Boolean = activeSession != null

    fun banner(): SessionBanner? = activeSession?.banner

    fun cancel(): RouteResult {
        val session = activeSession ?: return RouteResult(fallback.reply(), null)
        val reply = session.cancel()
        activeSession = null
        return RouteResult(reply.text, null, reply.reply)
    }

    fun handle(text: String, nowMillis: Long = System.currentTimeMillis()): RouteResult {
        activeSession?.let { session ->
            progress.stage(Stage.Probe, session.banner.sheetName)
            val reply = session.handle(text, nowMillis)
            if (reply.active) {
                return RouteResult(reply.text, reply.banner ?: session.banner, reply.reply)
            }
            activeSession = null
            return RouteResult(reply.text, null, reply.reply)
        }

        progress.stage(Stage.Detect, null)
        for (feature in features) {
            when (val decision = feature.tryStart(text)) {
                is StartDecision.Started -> {
                    activeSession = decision.session
                    progress.stage(Stage.Answer, decision.session.banner.sheetName)
                    return RouteResult(decision.firstReply, decision.session.banner, decision.session.lastReply)
                }
                is StartDecision.NearMiss -> return RouteResult(decision.helpReply, null)
                StartDecision.NoMatch -> Unit
            }
        }
        return RouteResult(fallback.reply(), null)
    }
}
