package com.offlinedeviceagent.core

class ConversationFallback(private val reply: String = REPLY) {
    fun reply(): String = reply

    companion object {
        const val REPLY =
            "I can answer questions about your notifications, texts and calls. " +
                "Try: check missed calls today."
    }
}
