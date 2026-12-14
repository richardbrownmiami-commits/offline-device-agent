package com.offlinedeviceagent.ui

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.offlinedeviceagent.core.Reply
import com.offlinedeviceagent.core.ReplyBreakdown
import com.offlinedeviceagent.core.ReplyRow
import com.offlinedeviceagent.core.Stage
import com.offlinedeviceagent.core.ValueCount
import com.offlinedeviceagent.ui.theme.AgentShapes
import com.offlinedeviceagent.ui.theme.LocalAgentColors
import com.offlinedeviceagent.ui.theme.TabularTypography
import com.offlinedeviceagent.ui.theme.AgentTheme
import kotlinx.coroutines.delay

@Composable
fun UserMessageBubble(text: String, timestamp: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth(0.82f).align(Alignment.CenterEnd)
                    .clip(AgentShapes.userBubble)
                    .background(MaterialTheme.colorScheme.primary)
                    .border(1.dp, LocalAgentColors.current.outlineStrong, AgentShapes.userBubble)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                SelectionContainer {
                    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onPrimary)
                }
                Text(timestamp, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.72f))
            }
        }
    }
}

@Composable
fun AssistantTextBubble(text: String, timestamp: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        Column(
            Modifier.fillMaxWidth(0.92f)
                .clip(AgentShapes.assistantBubble)
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline, AgentShapes.assistantBubble)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            SelectionContainer {
                Text(text, style = MaterialTheme.typography.bodyLarge, color = LocalAgentColors.current.textPrimary)
            }
            Text(timestamp, style = MaterialTheme.typography.labelSmall, color = LocalAgentColors.current.textSecondary)
        }
    }
}

@Composable
fun ReplyDataBubble(reply: Reply.Data, timestamp: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        Column(
            Modifier.fillMaxWidth(0.92f)
                .clip(AgentShapes.assistantBubble)
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline, AgentShapes.assistantBubble)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(reply.header.substringBefore("\n"), style = MaterialTheme.typography.titleMedium, color = LocalAgentColors.current.textPrimary)
                    Column(
                        Modifier.fillMaxWidth()
                            .clip(AgentShapes.row)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(1.dp, MaterialTheme.colorScheme.outline, AgentShapes.row),
                    ) {
                        reply.rows.forEachIndexed { index, row ->
                            DataRow(row)
                            if (index != reply.rows.lastIndex) {
                                Spacer(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outline))
                            }
                        }
                    }
                    reply.breakdown?.let { BreakdownChips(it) }
                    reply.question?.let {
                        Text(it, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.primary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        reply.filters.forEach { StaticChip(it) }
                    }
                    reply.footer?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = LocalAgentColors.current.textSecondary)
                    }
                }
            }
            Text(timestamp, style = MaterialTheme.typography.labelSmall, color = LocalAgentColors.current.textSecondary)
        }
    }
}

@Composable
private fun DataRow(row: ReplyRow) {
    val colors = LocalAgentColors.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(row.time, style = MaterialTheme.typography.labelSmall, color = LocalAgentColors.current.textSecondary)
            val annotated = buildAnnotatedString {
                pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = colors.textPrimary))
                append(row.from)
                pop()
                if (row.message.isNotBlank()) {
                    append("  ")
                    pushStyle(SpanStyle(color = colors.textPrimary))
                    append(row.message)
                    pop()
                }
            }
            Text(annotated, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        row.tag?.let { StaticChip(it) }
    }
}

@Composable
private fun BreakdownChips(breakdown: ReplyBreakdown) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(breakdown.label, style = MaterialTheme.typography.labelSmall, color = LocalAgentColors.current.textSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            breakdown.values.forEach { StaticChip(it.value, count = it.count) }
        }
    }
}

@Composable
fun StaticChip(label: String, count: Int? = null, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = AgentShapes.chip,
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(Modifier.padding(horizontal = 9.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = LocalAgentColors.current.textSecondary)
            count?.let {
                Spacer(Modifier.width(4.dp))
                Text(it.toString(), style = TabularTypography, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
fun ReplyNoticeBubble(reply: Reply.Notice, timestamp: String, modifier: Modifier = Modifier) {
    val accent = when (reply.kind) {
        Reply.Notice.Kind.Info -> MaterialTheme.colorScheme.primary
        Reply.Notice.Kind.Warning -> LocalAgentColors.current.warning
        Reply.Notice.Kind.Blocked -> MaterialTheme.colorScheme.error
    }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        Row(
            Modifier.fillMaxWidth(0.92f)
                .clip(AgentShapes.assistantBubble)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, MaterialTheme.colorScheme.outline, AgentShapes.assistantBubble),
        ) {
            Spacer(Modifier.width(4.dp).fillMaxHeight().background(accent))
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(reply.text, style = MaterialTheme.typography.bodyLarge, color = LocalAgentColors.current.textPrimary)
                Text(timestamp, style = MaterialTheme.typography.labelSmall, color = LocalAgentColors.current.textSecondary)
            }
        }
    }
}

@Composable
fun ThinkingBubble(stage: Stage, detail: String? = null, modifier: Modifier = Modifier) {
    val label = thinkingLabel(ProgressState(stage, detail))
    val context = LocalContext.current
    var animationsEnabled by remember {
        androidx.compose.runtime.mutableStateOf(systemAnimationsEnabled(context))
    }
    LaunchedEffect(context) {
        while (true) {
            delay(500)
            animationsEnabled = systemAnimationsEnabled(context)
        }
    }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        Row(
            Modifier.fillMaxWidth(0.92f)
                .clip(AgentShapes.assistantBubble)
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline, AgentShapes.assistantBubble)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(3) { index ->
                if (animationsEnabled) AnimatedThinkingDot(index)
                else StaticThinkingDot(index)
            }
            Text(label, style = MaterialTheme.typography.labelSmall, color = LocalAgentColors.current.textSecondary)
        }

        @Composable
        private fun AnimatedThinkingDot(index: Int) {
            val transition = rememberInfiniteTransition(label = "thinking-dot-$index")
            val alpha by transition.animateFloat(
                initialValue = 0.35f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(400, delayMillis = index * 130), RepeatMode.Reverse),
                label = "thinking-alpha-$index",
            )
            val scale by transition.animateFloat(
                initialValue = 0.82f,
                targetValue = 1.15f,
                animationSpec = infiniteRepeatable(tween(400, delayMillis = index * 130), RepeatMode.Reverse),
                label = "thinking-scale-$index",
            )
            Box(
                Modifier.padding(end = if (index == 2) 12.dp else 5.dp)
                    .size(6.dp)
                    .scale(scale)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = alpha), CircleShape),
            )
        }

        @Composable
        private fun StaticThinkingDot(index: Int) {
            Box(
                Modifier.padding(end = if (index == 2) 12.dp else 5.dp)
                    .size(6.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.7f), CircleShape),
            )
        }

        private fun systemAnimationsEnabled(context: android.content.Context): Boolean =
            runCatching {
                Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
            }.getOrDefault(true)
    }
}

@Composable
fun SessionBannerCard(
    sheet: String,
    filters: String,
    stage: Stage,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var seconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            seconds += 30
        }
    }
    Column(
        modifier.fillMaxWidth()
            .clip(AgentShapes.banner)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), AgentShapes.banner)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Data request - $sheet", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.height(48.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.error),
            ) { Text("Cancel", color = MaterialTheme.colorScheme.error) }
        }
        StageStepper(stage)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            filters.split(" / ").filter { it.isNotBlank() }.forEach { StaticChip(it) }
        }
        Text(
            "Ends after 10 min of silence" + if (seconds > 0) " · ${10 - seconds / 60} min left" else "",
            style = MaterialTheme.typography.labelSmall,
            color = LocalAgentColors.current.textSecondary,
        )
    }
}

@Composable
private fun StageStepper(stage: Stage) {
    val steps = listOf("Detect", "Probe", "Answer", "Edit")
    val current = when (stage) {
        Stage.Detect -> 0
        Stage.Probe -> 1
        Stage.Answer -> 2
        Stage.Edit -> 3
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        steps.forEachIndexed { index, label ->
            val active = index == current
            val done = index < current
            val color = when {
                active || done -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.outline
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(if (active) 14.dp else 10.dp), contentAlignment = Alignment.Center) {
                    if (active) Canvas(Modifier.size(14.dp)) {
                        drawCircle(color, style = Stroke(width = 2.dp.toPx()))
                    }
                    Box(
                        Modifier.size(if (active) 8.dp else 6.dp)
                            .background(if (done || active) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
                            .then(if (!done && !active) Modifier.border(1.dp, color, CircleShape) else Modifier),
                    )
                }
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal),
                    color = if (active) MaterialTheme.colorScheme.primary else LocalAgentColors.current.textSecondary,
                )
            }
            if (index != steps.lastIndex) {
                Spacer(
                    Modifier.weight(1f).height(2.dp)
                        .background(if (index < current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                )
            }
        }
    }
}

@Composable
fun EmptyChatState(modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Canvas(
            Modifier.size(64.dp)
                .clip(AgentShapes.card)
                .background(MaterialTheme.colorScheme.primaryContainer)
                .padding(15.dp),
        ) {
            val stroke = 3.dp.toPx()
            drawCircle(primary, radius = size.minDimension * 0.36f, style = Stroke(stroke))
            drawLine(
                primary,
                androidx.compose.ui.geometry.Offset(size.width * 0.24f, size.height * 0.5f),
                androidx.compose.ui.geometry.Offset(size.width * 0.44f, size.height * 0.68f),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
            drawLine(
                primary,
                androidx.compose.ui.geometry.Offset(size.width * 0.44f, size.height * 0.68f),
                androidx.compose.ui.geometry.Offset(size.width * 0.78f, size.height * 0.3f),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
        Spacer(Modifier.height(16.dp))
        Text("Ask about your phone", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text("check latest notification from Mom", color = LocalAgentColors.current.textSecondary)
        Text("show missed calls today", color = LocalAgentColors.current.textSecondary)
        Text("tell me texts from Rahul", color = LocalAgentColors.current.textSecondary)
    }
}

@Composable
fun ChatInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth()
            .clip(AgentShapes.input)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline, AgentShapes.input)
            .padding(start = 16.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = value,
            onValueChange = { onValueChange(it.take(500)) },
            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = LocalAgentColors.current.textPrimary),
            maxLines = 4,
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) Text("Type a message", color = LocalAgentColors.current.textSecondary, style = MaterialTheme.typography.bodyLarge)
                    inner()
                }
            },
        )
        val enabled = value.isNotBlank()
        val sendInk = if (enabled) MaterialTheme.colorScheme.onPrimary else LocalAgentColors.current.textSecondary
        val sendFill = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
        val sendBorder = if (enabled) MaterialTheme.colorScheme.primary else LocalAgentColors.current.outlineStrong
        Box(
            Modifier.size(48.dp)
                .semantics { contentDescription = "Send message" }
                .padding(2.dp)
                .size(44.dp)
                .clip(CircleShape)
                .background(sendFill)
                .border(1.dp, sendBorder, CircleShape)
                .clickable(enabled = enabled, onClick = onSend),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(20.dp)) {
                drawLine(sendInk, androidx.compose.ui.geometry.Offset(size.width * .15f, size.height * .5f), androidx.compose.ui.geometry.Offset(size.width * .78f, size.height * .5f), 2.dp.toPx(), StrokeCap.Round)
                drawLine(sendInk, androidx.compose.ui.geometry.Offset(size.width * .55f, size.height * .23f), androidx.compose.ui.geometry.Offset(size.width * .82f, size.height * .5f), 2.dp.toPx(), StrokeCap.Round)
                drawLine(sendInk, androidx.compose.ui.geometry.Offset(size.width * .55f, size.height * .77f), androidx.compose.ui.geometry.Offset(size.width * .82f, size.height * .5f), 2.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}

@Preview(name = "User bubble light")
@Composable private fun UserBubbleLightPreview() { PreviewTheme(false) { UserMessageBubble("check calls today", "9:41 AM") } }
@Preview(name = "User bubble dark", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable private fun UserBubbleDarkPreview() { PreviewTheme(true) { UserMessageBubble("check calls today", "9:41 AM") } }
@Preview(name = "Assistant text light")
@Composable private fun AssistantTextLightPreview() { PreviewTheme(false) { AssistantTextBubble("I can answer questions about your notifications.", "9:41 AM") } }
@Preview(name = "Assistant text dark", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable private fun AssistantTextDarkPreview() { PreviewTheme(true) { AssistantTextBubble("I can answer questions about your notifications.", "9:41 AM") } }
@Preview(name = "Data reply light")
@Composable private fun DataReplyLightPreview() {
    PreviewTheme(false) { PreviewDataReply() }
}
@Preview(name = "Data reply dark", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable private fun DataReplyDarkPreview() { PreviewTheme(true) { PreviewDataReply() } }
@Preview(name = "Notices")
@Composable private fun NoticeVariantsPreview() {
    PreviewTheme(false) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ReplyNoticeBubble(Reply.Notice(Reply.Notice.Kind.Info, "Information"), "9:41 AM")
            ReplyNoticeBubble(Reply.Notice(Reply.Notice.Kind.Warning, "Warning"), "9:41 AM")
            ReplyNoticeBubble(Reply.Notice(Reply.Notice.Kind.Blocked, "Blocked"), "9:41 AM")
        }
    }
}
@Preview(name = "Notices dark", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable private fun NoticeVariantsDarkPreview() {
    PreviewTheme(true) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ReplyNoticeBubble(Reply.Notice(Reply.Notice.Kind.Info, "Information"), "9:41 AM")
            ReplyNoticeBubble(Reply.Notice(Reply.Notice.Kind.Warning, "Warning"), "9:41 AM")
            ReplyNoticeBubble(Reply.Notice(Reply.Notice.Kind.Blocked, "Blocked"), "9:41 AM")
        }
    }
}
@Preview(name = "Thinking stages")
@Composable private fun ThinkingStagesPreview() {
    PreviewTheme(false) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Stage.entries.forEach { ThinkingBubble(it, "Notification") }
        }
    }
}
@Preview(name = "Thinking stages dark", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable private fun ThinkingStagesDarkPreview() {
    PreviewTheme(true) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Stage.entries.forEach { ThinkingBubble(it, "Notification") }
        }
    }
}

@Preview(name = "Thinking Detect")
@Composable private fun ThinkingDetectPreview() { PreviewTheme(false) { ThinkingBubble(Stage.Detect) } }
@Preview(name = "Thinking Probe")
@Composable private fun ThinkingProbePreview() { PreviewTheme(false) { ThinkingBubble(Stage.Probe, "Notification") } }
@Preview(name = "Thinking Answer")
@Composable private fun ThinkingAnswerPreview() { PreviewTheme(false) { ThinkingBubble(Stage.Answer) } }
@Preview(name = "Thinking Edit")
@Composable private fun ThinkingEditPreview() { PreviewTheme(false) { ThinkingBubble(Stage.Edit) } }
@Preview(name = "Thinking Detect dark", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable private fun ThinkingDetectDarkPreview() { PreviewTheme(true) { ThinkingBubble(Stage.Detect) } }
@Preview(name = "Thinking Probe dark", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable private fun ThinkingProbeDarkPreview() { PreviewTheme(true) { ThinkingBubble(Stage.Probe, "Notification") } }
@Preview(name = "Thinking Answer dark", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable private fun ThinkingAnswerDarkPreview() { PreviewTheme(true) { ThinkingBubble(Stage.Answer) } }
@Preview(name = "Thinking Edit dark", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable private fun ThinkingEditDarkPreview() { PreviewTheme(true) { ThinkingBubble(Stage.Edit) } }
@Preview(name = "Session banner stages")
@Composable private fun SessionBannerPreview() {
    PreviewTheme(false) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Stage.entries.forEach { SessionBannerCard("Notification", "Notification / From: Mom / newest first", it, {}) }
        }
    }
}
@Preview(name = "Session banner stages dark", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable private fun SessionBannerDarkPreview() {
    PreviewTheme(true) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Stage.entries.forEach { SessionBannerCard("Notification", "Notification / From: Mom / newest first", it, {}) }
        }
    }
}
@Preview(name = "Banner Detect")
@Composable private fun BannerDetectPreview() { PreviewTheme(false) { SessionBannerCard("Notification", "Notification / From: Mom", Stage.Detect, {}) } }
@Preview(name = "Banner Probe")
@Composable private fun BannerProbePreview() { PreviewTheme(false) { SessionBannerCard("Notification", "Notification / From: Mom", Stage.Probe, {}) } }
@Preview(name = "Banner Answer")
@Composable private fun BannerAnswerPreview() { PreviewTheme(false) { SessionBannerCard("Notification", "Notification / From: Mom", Stage.Answer, {}) } }
@Preview(name = "Banner Edit")
@Composable private fun BannerEditPreview() { PreviewTheme(false) { SessionBannerCard("Notification", "Notification / From: Mom", Stage.Edit, {}) } }
@Preview(name = "Banner Detect dark", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable private fun BannerDetectDarkPreview() { PreviewTheme(true) { SessionBannerCard("Notification", "Notification / From: Mom", Stage.Detect, {}) } }
@Preview(name = "Banner Probe dark", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable private fun BannerProbeDarkPreview() { PreviewTheme(true) { SessionBannerCard("Notification", "Notification / From: Mom", Stage.Probe, {}) } }
@Preview(name = "Banner Answer dark", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable private fun BannerAnswerDarkPreview() { PreviewTheme(true) { SessionBannerCard("Notification", "Notification / From: Mom", Stage.Answer, {}) } }
@Preview(name = "Banner Edit dark", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable private fun BannerEditDarkPreview() { PreviewTheme(true) { SessionBannerCard("Notification", "Notification / From: Mom", Stage.Edit, {}) } }
@Preview(name = "Empty state")
@Composable private fun EmptyStatePreview() { PreviewTheme(false) { EmptyChatState() } }
@Preview(name = "Empty state dark", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable private fun EmptyStateDarkPreview() { PreviewTheme(true) { EmptyChatState() } }
@Preview(name = "Input")
@Composable private fun InputPreview() { PreviewTheme(false) { ChatInputBar("", {}, {}) } }
@Preview(name = "Input dark", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable private fun InputDarkPreview() { PreviewTheme(true) { ChatInputBar("", {}, {}) } }

@Composable
private fun PreviewTheme(dark: Boolean, content: @Composable () -> Unit) {
    AgentTheme(darkTheme = dark, content = content)
}

@Composable
private fun PreviewDataReply() {
    ReplyDataBubble(
        Reply.Data(
            "7 notifications",
            listOf(
                ReplyRow("2m ago", "Mom", "Bank alert", "Bank"),
                ReplyRow("10m ago", "Rahul", "Hello", "WhatsApp"),
            ),
            ReplyBreakdown("By app", listOf(ValueCount("WhatsApp", 4), ValueCount("Messages", 2))),
            listOf("Notification", "From: Mom", "Newest first"),
            "Which app?",
            "Say a new name, app or time to change it, or done.",
            "preview",
        ),
        "9:41 AM",
    )
}
