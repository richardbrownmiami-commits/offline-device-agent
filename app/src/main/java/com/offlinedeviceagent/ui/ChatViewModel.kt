package com.offlinedeviceagent.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.offlinedeviceagent.core.ConversationFallback
import com.offlinedeviceagent.core.EngineProgress
import com.offlinedeviceagent.core.EngineDecision
import com.offlinedeviceagent.core.FeatureRouter
import com.offlinedeviceagent.core.Reply
import com.offlinedeviceagent.core.SessionBanner
import com.offlinedeviceagent.core.Stage
import com.offlinedeviceagent.data.DeviceDatabase
import com.offlinedeviceagent.data.RoomSheetRepository
import com.offlinedeviceagent.feature.devicedata.DeviceDataFeature
import com.offlinedeviceagent.feature.devicedata.IndexStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class ChatMessage(
    val id: Long,
    val isUser: Boolean,
    val reply: Reply,
    val timestamp: String,
    val isThinking: Boolean = false,
)

data class ProgressState(val stage: Stage = Stage.Detect, val detail: String? = null)

class ChatViewModel(application: Application) : AndroidViewModel(application), EngineProgress {
    private val nextId = AtomicLong()
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()
    private val _progress = MutableStateFlow(ProgressState())
    val progress: StateFlow<ProgressState> = _progress.asStateFlow()
    private val _banner = MutableStateFlow<SessionBanner?>(null)
    val banner: StateFlow<SessionBanner?> = _banner.asStateFlow()
    private val decisions = mutableListOf<EngineDecision>()
    private val router = createRouter(application)

    override fun stage(stage: Stage, detail: String?) {
        _progress.value = ProgressState(stage, detail)
    }

    fun beginExchange(text: String): Long {
        val timestamp = timestamp()
        val thinkingId = nextId.incrementAndGet()
        _messages.update {
            it + ChatMessage(nextId.incrementAndGet(), true, Reply.Text(text), timestamp) +
                ChatMessage(thinkingId, false, Reply.Text(""), timestamp, isThinking = true)
        }
        _progress.value = ProgressState(Stage.Detect)
        return thinkingId
    }

    fun finishExchange(id: Long, reply: Reply) {
        _messages.update { messages ->
            messages.map { if (it.id == id) it.copy(reply = reply, isThinking = false) else it }
        }
    }

    fun updateBanner(banner: SessionBanner?) {
        _banner.value = banner
    }

    fun handle(text: String) = router.handle(text).also { _banner.value = it.banner }

    fun cancelSession() {
        val result = router.cancel()
        _banner.value = null
        val timestamp = timestamp()
        _messages.update { it + ChatMessage(nextId.incrementAndGet(), false, result.reply, timestamp) }
    }

    private fun timestamp() = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())

    private fun createRouter(application: Application): FeatureRouter {
        val repository = RoomSheetRepository(DeviceDatabase.get(application).deviceDao())
        val store = IndexStore { name ->
            application.assets.open("index/$name").bufferedReader().use { it.readText() }
        }
        return FeatureRouter(
            features = listOf(
                DeviceDataFeature(
                    repository = repository,
                    indexStore = store,
                    recordDecision = { decision ->
                        synchronized(decisions) {
                            decisions.add(0, decision)
                            if (decisions.size > 100) decisions.removeAt(decisions.lastIndex)
                        }
                    },
                    progress = this,
                ),
            ),
            fallback = ConversationFallback(),
            progress = this,
        )
    }
}

fun thinkingLabel(progress: ProgressState): String = when (progress.stage) {
    Stage.Detect -> "Checking your request..."
    Stage.Probe -> "Filtering ${progress.detail ?: "your data"}..."
    Stage.Answer -> "Preparing the answer..."
    Stage.Edit -> "Updating filters..."
}
