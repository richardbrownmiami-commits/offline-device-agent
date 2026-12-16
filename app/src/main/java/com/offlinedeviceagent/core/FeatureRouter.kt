package com.offlinedeviceagent.core

class FeatureRouter(
    private val features: List<Feature>,
    private val fallback: ConversationFallback,
    private val progress: EngineProgress? = null,
) {
    private var activeSession: Session? = null

    fun hasActiveSession(): Boolean = activeSession != null

    fun banner(): SessionBanner? = activeSession?.banner

    fun cancel(): RouteResult {
        val session = activeSession ?: return RouteResult(fallback.reply(), null)
        val reply = session.cancel()
        activeSession = null
        return RouteResult(reply.text, null)
    }

    fun handle(text: String, nowMillis: Long = System.currentTimeMillis()): RouteResult {
        progress?.onProgress(Stage.DETECT, null)
        activeSession?.let { session ->
            val reply = session.handle(text, nowMillis)
            if (reply.active) {
                return RouteResult(reply.text, reply.banner ?: session.banner)
            }
            progress?.onProgress(Stage.ANSWER, null)
            activeSession = null
            return RouteResult(reply.text, null)
        }

        for (feature in features) {
            when (val decision = feature.tryStart(text)) {
                is StartDecision.Started -> {
                    activeSession = decision.session
                    return RouteResult(decision.firstReply, decision.session.banner)
                }
                is StartDecision.NearMiss -> {
                    progress?.onProgress(Stage.ANSWER, null)
                    return RouteResult(decision.helpReply, null)
                }
                StartDecision.NoMatch -> Unit
            }
        }
        progress?.onProgress(Stage.ANSWER, null)
        return RouteResult(fallback.reply(), null)
    }
}
