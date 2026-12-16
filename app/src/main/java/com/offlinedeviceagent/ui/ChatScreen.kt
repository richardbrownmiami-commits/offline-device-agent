package com.offlinedeviceagent.ui

import android.content.res.Configuration
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.offlinedeviceagent.core.SessionBanner
import com.offlinedeviceagent.core.Stage
import com.offlinedeviceagent.core.label
import org.json.JSONObject

@Composable
@OptIn(ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
fun ChatScreen(
    onDataCheck: () -> Unit,
    onSetup: () -> Unit,
    onSettings: () -> Unit,
) {
    val viewModel: ChatViewModel = viewModel()
    val messages by viewModel.messages.collectAsState()
    val banner by viewModel.banner.collectAsState()
    val thinking by viewModel.thinking.collectAsState()
    var input by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val emptyExamples = remember {
        val json = JSONObject(context.assets.open("index/chat.json").bufferedReader().use { it.readText() })
        val values = json.getJSONArray("emptyExamples")
        (0 until values.length()).map(values::getString)
    }
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    val send: (String) -> Unit = {
        if (viewModel.submit(it)) input = ""
    }

    LaunchedEffect(messages.size, thinking, imeBottom) {
        val itemCount = messages.size + if (thinking != null) 1 else 0
        if (itemCount > 0) listState.animateScrollToItem(itemCount - 1)
    }

    Column(
        Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding()
            .imePadding(),
    ) {
        ChatHeader(
            keyboardOpen = imeBottom > 0,
            menuOpen = menuOpen,
            onMenuChange = { menuOpen = it },
            onDataCheck = onDataCheck,
            onSetup = onSetup,
            onSettings = onSettings,
        )
        AnimatedVisibility(visible = banner != null) {
            banner?.let { SessionBar(it, viewModel::cancelSession, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (messages.isEmpty() && thinking == null) {
                item(key = "empty") { EmptyState(emptyExamples) }
            }
            items(messages, key = { it.id }) { message ->
                ChatBubble(message)
            }
            thinking?.let { state ->
                item(key = "thinking") {
                    Crossfade(targetState = state.reply, label = "thinking-to-reply") { reply ->
                        if (reply == null) {
                            ThinkingBubble(state.stage, state.sheetName)
                        } else {
                            ChatBubble(
                                ChatMessage(
                                    id = Long.MIN_VALUE,
                                    sender = ChatMessage.Sender.ASSISTANT,
                                    reply = reply,
                                    timestamp = state.timestamp.orEmpty(),
                                ),
                            )
                        }
                    }
                }
            }
        }
        ChatInputBar(
            value = input,
            onValueChange = { input = it },
            onSend = send,
            enabled = thinking == null,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        )
    }
}

@Composable
private fun ChatHeader(
    keyboardOpen: Boolean,
    menuOpen: Boolean,
    onMenuChange: (Boolean) -> Unit,
    onDataCheck: () -> Unit,
    onSetup: () -> Unit,
    onSettings: () -> Unit,
) {
    val outlineColor = MaterialTheme.colorScheme.outline
    Row(
        Modifier.fillMaxWidth().height(52.dp).drawBehind {
            drawLine(
                color = outlineColor,
                start = androidx.compose.ui.geometry.Offset(0f, size.height - 1.dp.toPx()),
                end = androidx.compose.ui.geometry.Offset(size.width, size.height - 1.dp.toPx()),
                strokeWidth = 1.dp.toPx(),
            )
        }.padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text("Offline Device Agent", style = MaterialTheme.typography.titleMedium, maxLines = 1)
            if (!keyboardOpen) {
                Text(
                    "Private, on-device search",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        Box {
            Box(
                Modifier.size(44.dp).clip(CircleShape).clickable { onMenuChange(true) }
                    .semantics { contentDescription = "More options" },
                contentAlignment = Alignment.Center,
            ) {
                Text("⋮", style = MaterialTheme.typography.titleMedium, fontSize = 24.sp)
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { onMenuChange(false) }) {
                DropdownMenuItem(text = { Text("Setup") }, onClick = { onMenuChange(false); onSetup() })
                DropdownMenuItem(text = { Text("Settings") }, onClick = { onMenuChange(false); onSettings() })
                DropdownMenuItem(text = { Text("Data check") }, onClick = { onMenuChange(false); onDataCheck() })
            }
        }
    }
}

@Composable
private fun SessionBar(
    banner: SessionBanner,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val current = banner.stage
    Surface(
        modifier = modifier.fillMaxWidth().height(56.dp)
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), RoundedCornerShape(12.dp)),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                Modifier.widthIn(max = 110.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Stage.entries.forEach { stage ->
                    StageDot(stage, current)
                }
                Text(current.label(), style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
            val filterText = banner.activeFilters.removePrefix("Filters: ")
                .removePrefix("${banner.sheetName} / ")
            Text(
                "${banner.sheetName} - $filterText",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box(Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp), contentAlignment = Alignment.Center) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.height(36.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Cancel", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun StageDot(stage: Stage, current: Stage) {
    val done = stage.ordinal < current.ordinal
    val selected = stage == current
    Box(
        Modifier.size(if (selected) 10.dp else 8.dp)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (done || selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                shape = CircleShape,
            )
            .background(
                if (done) MaterialTheme.colorScheme.primary else Color.Transparent,
                CircleShape,
            ),
    )
}

@Composable
private fun ChatBubble(message: ChatMessage) {
    val user = message.sender == ChatMessage.Sender.USER
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = if (user) Alignment.End else Alignment.Start,
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(if (user) 0.82f else 0.92f)
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = if (user) 0.35f else 1f),
                    bubbleShape(user),
                ),
            color = if (user) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
            shape = bubbleShape(user),
        ) {
            ReplyContent(
                reply = message.reply,
                color = if (user) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            )
        }
        Text(
            message.timestamp,
            modifier = Modifier.padding(top = 3.dp, start = 6.dp, end = 6.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun ReplyContent(reply: Reply, color: Color) {
    when (reply) {
        is Reply.Text -> SelectionContainer {
            Text(reply.text, Modifier.padding(12.dp), color = color, style = MaterialTheme.typography.bodyLarge)
        }
        is Reply.Notice -> SelectionContainer {
            Text(reply.text, Modifier.padding(12.dp), color = color, style = MaterialTheme.typography.bodyLarge)
        }
        is Reply.Data -> SelectionContainer {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(reply.header, color = color, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                if (reply.rows.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)),
                    ) {
                        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            reply.rows.forEach { Text(it, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium) }
                        }
                    }
                }
                reply.breakdownTitle?.let { Text(it, color = color, style = MaterialTheme.typography.bodyMedium) }
                if (reply.breakdown.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        reply.breakdown.forEach { (name, count) -> CountChip("$name $count") }
                    }
                }
                if (reply.filters.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        reply.filters.forEach { FilterChipText(it) }
                    }
                }
                reply.question?.let {
                    Text(it, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
                reply.footer?.let { Text(it, color = color, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

@Composable
private fun CountChip(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)),
    ) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun FilterChipText(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)),
    ) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun ThinkingBubble(stage: Stage, sheetName: String?) {
    val context = LocalContext.current
    val animationScale = Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    )
    val alpha by rememberInfiniteTransition(label = "thinking-dots").animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(500), RepeatMode.Reverse),
        label = "thinking-alpha",
    )
    val label = when (stage) {
        Stage.DETECT -> "Checking your request..."
        Stage.PROBE -> "Filtering ${sheetName.orEmpty()}..."
        Stage.ANSWER -> "Preparing the answer..."
        Stage.EDIT -> "Updating filters..."
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        Surface(
            Modifier.fillMaxWidth(0.92f).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp)),
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(20.dp),
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("•••", color = MaterialTheme.colorScheme.primary.copy(alpha = if (animationScale == 0f) 1f else alpha))
                Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun EmptyState(examples: List<String>) {
    Column(
        Modifier.fillMaxWidth().padding(top = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Ask about data stored on this device.", style = MaterialTheme.typography.titleMedium)
        examples.forEach { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun ChatInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: (String) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val canSend = value.isNotBlank() && enabled
    Row(
        modifier = modifier
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(28.dp))
            .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            textStyle = TextStyle(
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 16.sp,
                lineHeight = 23.sp,
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            maxLines = 4,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Send,
            ),
            keyboardActions = KeyboardActions(onSend = { if (canSend) onSend(value) }),
            decorationBox = { innerTextField ->
                Box {
                    if (value.isEmpty()) {
                        Text("Type a message", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    innerTextField()
                }
            },
        )
        Box(
            Modifier.size(44.dp).clip(CircleShape)
                .background(if (canSend) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                .clickable(enabled = canSend) { onSend(value) }
                .semantics { contentDescription = "Send" },
            contentAlignment = Alignment.Center,
        ) {
            Text("➤", color = if (canSend) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.surface, fontSize = 18.sp)
        }
    }
}

private fun bubbleShape(user: Boolean) = if (user) {
    RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp)
} else {
    RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 20.dp)
}

@Preview(name = "User bubble light", uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Preview(name = "User bubble dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun UserBubblePreview() {
    AppTheme { ChatBubble(ChatMessage(1, ChatMessage.Sender.USER, Reply.Text("Hello there"), "9:41 AM")) }
}

@Preview(name = "Assistant bubble light", uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Preview(name = "Assistant bubble dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun AssistantBubblePreview() {
    AppTheme { ChatBubble(ChatMessage(2, ChatMessage.Sender.ASSISTANT, Reply.Text("Here is your answer."), "9:42 AM")) }
}

@Preview(name = "Notice bubble light", uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Preview(name = "Notice bubble dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun NoticeBubblePreview() {
    AppTheme {
        ChatBubble(
            ChatMessage(3, ChatMessage.Sender.ASSISTANT, Reply.Notice(Reply.Notice.Kind.INFO, "No rows match these filters."), "9:43 AM"),
        )
    }
}

@Preview(name = "Data reply light", uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Preview(name = "Data reply dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun DataReplyPreview() {
    AppTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            ChatBubble(
                ChatMessage(
                    4,
                    ChatMessage.Sender.ASSISTANT,
                    Reply.Data(
                    "7 notifications. Newest 3:",
                    listOf("just now - Caller - Transfer received (App)", "1 hour ago - Contact - Invoice (Messaging app)"),
                    "By app:",
                    listOf("Financial app" to 3, "Messaging app" to 2),
                    "Which app?",
                    listOf("Notification", "newest first"),
                    "Say another filter.",
                    ),
                    "9:44 AM",
                ),
            )
        }
    }
}

@Preview(name = "Thinking detect light", uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Preview(name = "Thinking detect dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ThinkingDetectPreview() { AppTheme { ThinkingBubble(Stage.DETECT, null) } }

@Preview(name = "Thinking probe light", uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Preview(name = "Thinking probe dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ThinkingProbePreview() { AppTheme { ThinkingBubble(Stage.PROBE, "Notification") } }

@Preview(name = "Thinking answer light", uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Preview(name = "Thinking answer dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ThinkingAnswerPreview() { AppTheme { ThinkingBubble(Stage.ANSWER, "Call") } }

@Preview(name = "Thinking edit light", uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Preview(name = "Thinking edit dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ThinkingEditPreview() { AppTheme { ThinkingBubble(Stage.EDIT, "SMS") } }

@Preview(name = "Session detect light", uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Preview(name = "Session detect dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun SessionDetectPreview() { AppTheme { SessionBar(SessionBanner("Call", "Filters: Call / newest first", Stage.DETECT), {}) } }

@Preview(name = "Session probe light", uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Preview(name = "Session probe dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun SessionProbePreview() { AppTheme { SessionBar(SessionBanner("Call", "Filters: Call / From = Mom", Stage.PROBE), {}) } }

@Preview(name = "Session answer light", uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Preview(name = "Session answer dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun SessionAnswerPreview() { AppTheme { SessionBar(SessionBanner("Notification", "Filters: Notification", Stage.ANSWER), {}) } }

@Preview(name = "Session edit light", uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Preview(name = "Session edit dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun SessionEditPreview() { AppTheme { SessionBar(SessionBanner("SMS", "Filters: SMS / newest first", Stage.EDIT), {}) } }

@Preview(name = "Input light", uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Preview(name = "Input dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun InputPreview() {
    AppTheme {
        var value by remember { mutableStateOf("") }
        ChatInputBar(value, { value = it }, {})
    }
}

@Preview(name = "Empty light", uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Preview(name = "Empty dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun EmptyPreview() {
    AppTheme { EmptyState(listOf("Example request one", "Example request two", "Example request three")) }
}
