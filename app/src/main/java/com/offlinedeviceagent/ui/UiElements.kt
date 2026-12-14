package com.offlinedeviceagent.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.offlinedeviceagent.ui.theme.AgentShapes
import com.offlinedeviceagent.ui.theme.LocalAgentColors

@Composable
fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = AgentShapes.card,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = LocalAgentColors.current.textPrimary)
            content()
        }
    }
}

@Composable
fun StatusChip(label: String, kind: StatusKind) {
    val tint = when (kind) {
        StatusKind.Success -> LocalAgentColors.current.success
        StatusKind.Warning -> LocalAgentColors.current.warning
        StatusKind.Error -> MaterialTheme.colorScheme.error
    }
    Surface(
        shape = AgentShapes.chip,
        color = tint.copy(alpha = 0.1f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.55f)),
    ) {
        Text(label, Modifier.padding(horizontal = 10.dp, vertical = 5.dp), style = MaterialTheme.typography.labelSmall, color = tint)
    }
}

enum class StatusKind { Success, Warning, Error }

@Composable
fun DataTableRow(cells: List<String>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            cells.forEachIndexed { index, cell ->
                Text(
                    cell,
                    modifier = if (index == 0) Modifier.width(78.dp) else Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalAgentColors.current.textPrimary,
                    maxLines = 2,
                )
            }
        }
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outline))
    }
}
