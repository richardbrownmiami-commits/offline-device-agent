package com.offlinedeviceagent.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

object AgentShapes {
    val bubble = RoundedCornerShape(20.dp)
    val userBubble = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 6.dp, bottomStart = 20.dp)
    val assistantBubble = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 6.dp)
    val card = RoundedCornerShape(16.dp)
    val banner = RoundedCornerShape(16.dp)
    val input = RoundedCornerShape(28.dp)
    val chip = RoundedCornerShape(12.dp)
    val row = RoundedCornerShape(12.dp)
}
