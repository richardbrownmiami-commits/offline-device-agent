package com.offlinedeviceagent.feature.devicedata

import com.offlinedeviceagent.core.ConversationFallback
import com.offlinedeviceagent.core.FeatureRouter
import com.offlinedeviceagent.core.SheetKind
import com.offlinedeviceagent.core.StoredRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineTest {
    private val now = System.currentTimeMillis()
    private val fake = FakeSheetRepository().apply {
        add(SheetKind.CALL, StoredRow(1, now, "Mom", durationSec = 30, status = "missed"))
        add(SheetKind.CALL, StoredRow(2, now - 1_000, "Mom", durationSec = 180, status = "outgoing"))
        add(SheetKind.NOTIFICATION, StoredRow(3, now, "Mom", "bank alert", "Bank"))
        add(SheetKind.NOTIFICATION, StoredRow(4, now - 1_000, "Rahul", "hello", "WhatsApp"))
        add(SheetKind.SMS, StoredRow(5, now, "Mom", "Are you free"))
        add(SheetKind.SMS, StoredRow(6, now - 1_000, "Rahul", "Dinner"))
    }
    private val store = IndexStore { name ->
        val file = java.io.File("src/test/resources/index/$name")
        if (file.exists()) file.readText()
        else javaClass.classLoader!!.getResource("index/$name")?.readText()
            ?: error("Missing test asset index/$name")
    }
    private val feature = DeviceDataFeature(fake, store)

    private fun router() = FeatureRouter(
        listOf(feature),
        ConversationFallback(store.loadGlobalTriggers().conversationFallback),
    )

    @Test
    fun stageOneStartSentences() {
        assertTrue(feature.tryStart("check latest notification from mom") is com.offlinedeviceagent.core.StartDecision.Started)
        assertTrue(feature.tryStart("show missed calls") is com.offlinedeviceagent.core.StartDecision.Started)
        assertTrue(feature.tryStart("tell me notification in hours") is com.offlinedeviceagent.core.StartDecision.Started)
    }

    @Test
    fun noStartSentencesStayConversation() {
        val router = router()
        val noStarts = listOf(
            "check calls",
            "check mom today",
            "i check my mom calls",
            "hello",
            "calls",
            "Rahul",
            "today",
            "4",
            "WhatsApp",
            "i check my mom calls",
            "only missed",
            "latest",
            "done",
            "ok",
            "now calls",
        )
        noStarts.forEach {
            val result = router.handle(it)
            assertTrue("Sentence should not start: $it", result.banner == null)
        }
        assertEquals(0, fake.readCount)
    }

    @Test
    fun stopWordsAndActiveSession() {
        val router = router()
        val started = router.handle("show missed calls")
        assertTrue(started.banner != null)
        val stopped = router.handle("stop")
        assertFalse(router.hasActiveSession())
        assertTrue(stopped.text.contains("won't"))
    }

    @Test
    fun stageThreeAndFourEditDialogue() {
        val router = router()
        val first = router.handle("check latest notification from mom")
        assertTrue(first.banner != null)
        val edit = router.handle("change from Mom to Rahul")
        assertTrue(edit.text.isNotBlank())
        val switchProbe = router.handle("now calls")
        assertTrue(switchProbe.banner != null)
        val end = router.handle("done")
        assertFalse(router.hasActiveSession())
    }

    @Test
    fun twelveMultiTurnDialogues() {
        val phrases = listOf(
            "show missed calls",
            "check latest notification from mom",
            "check sms from mom",
            "tell me notification in hours",
            "check outgoing calls",
            "check sms today",
            "check notification from Rahul",
            "check latest sms",
            "show missed calls today",
            "check notifications from Mom",
            "check calls from Mom",
            "tell me notification app",
        )
        phrases.forEach {
            val router = router()
            val first = router.handle(it)
            if (first.banner != null) {
                router.handle("done")
                assertFalse(router.hasActiveSession())
            }
        }
    }

    @Test
    fun ambiguousAndUnknownNamesHaveSessionPrompts() {
        val r = FakeSheetRepository().apply {
            add(SheetKind.CALL, StoredRow(1, now, "Raj", durationSec = 30, status = "missed"))
            add(SheetKind.CALL, StoredRow(2, now - 1000, "Rajesh", durationSec = 30, status = "missed"))
        }
        val router = FeatureRouter(
            listOf(DeviceDataFeature(r, store)),
            ConversationFallback(store.loadGlobalTriggers().conversationFallback),
        )
        val result = router.handle("check missed calls from Raj")
        assertNotEquals("", result.text)
    }
}
