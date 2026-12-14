package com.offlinedeviceagent.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.offlinedeviceagent.core.Reply
import com.offlinedeviceagent.core.Stage
import com.offlinedeviceagent.ui.theme.LocalAgentColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

const val MIN_THINKING_MS = 400L

@Composable
fun ChatScreen(
    onDataCheck: () -> Unit,
    onSetup: () -> Unit,
    onSettings: () -> Unit,
    chatViewModel: ChatViewModel = viewModel(),
) {
    val context = LocalContext.current
    val messages by chatViewModel.messages.collectAsState()
    val progress by chatViewModel.progress.collectAsState()
    val banner by chatViewModel.banner.collectAsState()
    var input by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size)
    }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding(),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp)) {
            Row(
                Modifier.fillMaxWidth().height(56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val menuDotColor = MaterialTheme.colorScheme.onSurface
                Column(Modifier.weight(1f)) {
                    Text("Offline Device Agent", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Offline - notifications, texts, calls",
                        style = MaterialTheme.typography.labelSmall,
                        color = LocalAgentColors.current.textSecondary,
                    )
                }
                Box {
                    TextButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier.size(48.dp).semantics { contentDescription = "Open menu" },
                    ) {
                        Canvas(Modifier.size(20.dp)) {
                            listOf(.25f, .5f, .75f).forEach {
                                drawCircle(menuDotColor, radius = 1.8.dp.toPx(), center = androidx.compose.ui.geometry.Offset(size.width / 2, size.height * it))
                            }
                        }
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Data check") }, onClick = { menuOpen = false; onDataCheck() })
                        DropdownMenuItem(text = { Text("Setup") }, onClick = { menuOpen = false; onSetup() })
                        DropdownMenuItem(text = { Text("Settings") }, onClick = { menuOpen = false; onSettings() })
                    }
                }
            }
            androidx.compose.foundation.layout.Spacer(
                Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outline),
            )
        }

        if (messages.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                EmptyChatState()
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
                state = listState,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "active-session-banner") {
                    AnimatedVisibility(
                        visible = banner != null,
                        enter = expandVertically() + fadeIn(),
                        exit = fadeOut(),
                    ) {
                        banner?.let { active ->
                            SessionBannerCard(
                                sheet = active.sheetName,
                                filters = active.activeFilters.removePrefix("Filters: "),
                                stage = if (progress.stage == Stage.Detect) Stage.Probe else progress.stage,
                                onCancel = {
                                    chatViewModel.cancelSession()
                                },
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                    }
                }
                itemsIndexed(messages, key = { _, message -> message.id }) { index, message ->
                    val nextMessage = messages.getOrNull(index + 1)
                    val spacing = if (nextMessage?.isUser == message.isUser) 0.dp else 6.dp
                    androidx.compose.animation.AnimatedVisibility(
                        visible = true,
                        enter = fadeIn(tween(150)) + slideInVertically(tween(150)) { it / 6 },
                        modifier = Modifier.padding(bottom = spacing),
                    ) {
                        Crossfade(targetState = message.isThinking, label = "assistant-thinking-crossfade") { thinking ->
                            if (message.isUser) {
                                UserMessageBubble((message.reply as? Reply.Text)?.text.orEmpty(), message.timestamp)
                            } else if (thinking) {
                                ThinkingBubble(progress.stage, progress.detail)
                            } else {
                                ReplyBubble(message.reply, message.timestamp)
                            }
                        }
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            ChatInputBar(
                value = input,
                onValueChange = { input = it },
                onSend = {
                    val text = input.trim()
                    if (text.isNotEmpty()) {
                        input = ""
                        val thinkingId = chatViewModel.beginExchange(text)
                        scope.launch {
                            yield()
                            val startedAt = System.nanoTime()
                            val result = withContext(Dispatchers.IO) { chatViewModel.handle(text) }
                            val elapsed = (System.nanoTime() - startedAt) / 1_000_000
                            if (elapsed < MIN_THINKING_MS) delay(MIN_THINKING_MS - elapsed)
                            chatViewModel.finishExchange(thinkingId, result.reply)
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun ReplyBubble(reply: Reply, timestamp: String) {
    when (reply) {
        is Reply.Text -> AssistantTextBubble(reply.text, timestamp)
        is Reply.Data -> ReplyDataBubble(reply, timestamp)
        is Reply.Notice -> ReplyNoticeBubble(reply, timestamp)
    }
}
