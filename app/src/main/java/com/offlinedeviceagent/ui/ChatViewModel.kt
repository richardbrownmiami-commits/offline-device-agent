package com.offlinedeviceagent.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.offlinedeviceagent.core.ConversationFallback
import com.offlinedeviceagent.core.EngineProgress
import com.offlinedeviceagent.core.EngineDecision
import com.offlinedeviceagent.core.FeatureRouter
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class ChatMessage(
    val id: Long,
    val sender: Sender,
    val reply: Reply,
    val timestamp: String,
) {
    enum class Sender { USER, ASSISTANT }
}

data class ThinkingState(
    val stage: Stage,
    val sheetName: String? = null,
    val reply: Reply? = null,
    val timestamp: String? = null,
)

class ChatViewModel(application: Application) : AndroidViewModel(application) {
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()
    private val _banner = MutableStateFlow<SessionBanner?>(null)
    val banner: StateFlow<SessionBanner?> = _banner.asStateFlow()
    private val _thinking = MutableStateFlow<ThinkingState?>(null)
    val thinking: StateFlow<ThinkingState?> = _thinking.asStateFlow()
    private val _decisions = MutableStateFlow<List<EngineDecision>>(emptyList())
    val decisions: StateFlow<List<EngineDecision>> = _decisions.asStateFlow()
    private val mutex = Mutex()
    private val modelScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ids = AtomicLong(0)
    private val actionIds = AtomicLong(0)
    private val timeFormat = SimpleDateFormat("h:mm a", Locale.getDefault())
    private val progress = object : EngineProgress {
        override fun onProgress(stage: Stage, sheetName: String?) {
            _thinking.value = ThinkingState(stage, sheetName)
        }
    }

    private val indexStore = IndexStore { name ->
        application.assets.open("index/$name").bufferedReader().use { it.readText() }
    }
    private val repository = RoomSheetRepository(DeviceDatabase.get(application).deviceDao())
    private val feature = DeviceDataFeature(
        repository,
        indexStore,
        recordDecision = { decision -> _decisions.value = (listOf(decision) + _decisions.value).take(100) },
        progress = progress,
    )
    private val router = FeatureRouter(
        features = listOf(feature),
        fallback = ConversationFallback(indexStore.loadGlobalTriggers().conversationFallback),
        progress = progress,
    )

    fun submit(input: String): Boolean {
        val text = input.trim()
        if (text.isEmpty() || _thinking.value != null) return false
        val actionId = actionIds.incrementAndGet()
        append(ChatMessage.Sender.USER, Reply.Text(text))
        _thinking.value = ThinkingState(Stage.DETECT)
        modelScope.launch {
            val startedAt = System.nanoTime()
            val result = withContext(Dispatchers.Default) {
                mutex.withLock { router.handle(text) }
            }
            if (actionIds.get() != actionId) return@launch
            val elapsed = (System.nanoTime() - startedAt) / 1_000_000
            if (elapsed < MIN_THINKING_MS) delay(MIN_THINKING_MS - elapsed)
            if (actionIds.get() != actionId) return@launch
            val reply = parseReply(result.text)
            _banner.value = result.banner
            _thinking.value = ThinkingState(
                stage = _thinking.value?.stage ?: Stage.ANSWER,
                sheetName = result.banner?.sheetName,
                reply = reply,
                timestamp = timeFormat.format(Date()),
            )
            delay(REPLY_CROSSFADE_MS)
            if (actionIds.get() != actionId) return@launch
            append(ChatMessage.Sender.ASSISTANT, reply)
            _banner.value = result.banner
            _thinking.value = null
        }
        return true
    }

    fun cancelSession() {
        val actionId = actionIds.incrementAndGet()
        _thinking.value = ThinkingState(Stage.EDIT, _banner.value?.sheetName)
        modelScope.launch {
            val result = withContext(Dispatchers.Default) {
                mutex.withLock { router.cancel() }
            }
            if (actionIds.get() != actionId) return@launch
            append(ChatMessage.Sender.ASSISTANT, Reply.Text(result.text))
            _banner.value = null
            _thinking.value = null
        }
    }

    private fun append(sender: ChatMessage.Sender, reply: Reply) {
        _messages.value = _messages.value + ChatMessage(
            id = ids.incrementAndGet(),
            sender = sender,
            reply = reply,
            timestamp = timeFormat.format(Date()),
        )
    }

    private fun parseReply(text: String): Reply {
        if (text.startsWith("No rows") || text.startsWith("No missed") || text.startsWith("No received")) {
            return Reply.Notice(Reply.Notice.Kind.INFO, text)
        }
        val lines = text.lines()
        val filterLine = lines.firstOrNull { it.startsWith("Filters: ") }
        val body = lines.filterNot { it == filterLine }
        val header = body.firstOrNull() ?: return Reply.Text(text)
        if (header.firstOrNull()?.isDigit() != true) return Reply.Text(text)

        val breakdownLine = body.firstOrNull { it.startsWith("By ") }
        var question: String? = null
        val breakdownValues = mutableListOf<Pair<String, Int>>()
        if (breakdownLine != null) {
            val payload = breakdownLine.substringAfter(": ", "")
            val separator = Regex("\\. (?=(Which|Whose|For what|How many))").find(payload)
            val valueText = separator?.let { payload.substring(0, it.range.first) } ?: payload
            question = separator?.let { payload.substring(it.range.last + 1) }
            valueText.split(", ").forEach { item ->
                val count = item.substringAfterLast(' ').toIntOrNull()
                if (count != null) breakdownValues += item.substringBeforeLast(' ') to count
            }
        }
        val footer = buildList {
            body.firstOrNull { it.startsWith("Showing the newest ") }?.let { add(it) }
            body.lastOrNull()?.takeIf { it.startsWith("Say a new name") }?.let { add(it) }
        }.takeIf { it.isNotEmpty() }?.joinToString("\n")
        val rows = body.drop(1).filterNot {
            it == breakdownLine || it.startsWith("Say a new name") || it.startsWith("Showing the newest ")
        }
        val filters = filterLine?.removePrefix("Filters: ")?.split(" / ").orEmpty()
        return Reply.Data(
            header = header,
            rows = rows,
            breakdownTitle = breakdownLine?.substringBefore(":"),
            breakdown = breakdownValues,
            question = question,
            filters = filters,
            footer = footer,
            rawText = text,
        )
    }

    override fun onCleared() {
        modelScope.cancel()
        super.onCleared()
    }

    companion object {
        const val MIN_THINKING_MS = 400L
        private const val REPLY_CROSSFADE_MS = 300L
    }
}
