package com.offlinedeviceagent.core

class FeatureRouter(
    private val features: List<Feature>,
    private val fallback: ConversationFallback,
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
        activeSession?.let { session ->
            val reply = session.handle(text, nowMillis)
            if (reply.active) {
                return RouteResult(reply.text, reply.banner ?: session.banner)
            }
            activeSession = null
            return RouteResult(reply.text, null)
        }

        for (feature in features) {
            when (val decision = feature.tryStart(text)) {
                is StartDecision.Started -> {
                    activeSession = decision.session
                    return RouteResult(decision.firstReply, decision.session.banner)
                }
                is StartDecision.NearMiss -> return RouteResult(decision.helpReply, null)
                StartDecision.NoMatch -> Unit
            }
        }
        return RouteResult(fallback.reply(), null)
    }
}
