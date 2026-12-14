package com.offlinedeviceagent.ui

import com.offlinedeviceagent.core.Stage
import org.junit.Assert.assertEquals
import org.junit.Test

class ThinkingLabelTest {
    @Test
    fun thinkingStageMappingCoversEveryStage() {
        val expected = mapOf(
            Stage.Detect to "Checking your request...",
            Stage.Probe to "Filtering Notification...",
            Stage.Answer to "Preparing the answer...",
            Stage.Edit to "Updating filters...",
        )
        assertEquals(Stage.entries.toSet(), expected.keys)
        expected.forEach { (stage, label) ->
            assertEquals(label, thinkingLabel(ProgressState(stage, "Notification")))
        }
    }
}
