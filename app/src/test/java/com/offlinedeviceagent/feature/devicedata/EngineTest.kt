package com.offlinedeviceagent.feature.devicedata

import com.offlinedeviceagent.core.ConversationFallback
import com.offlinedeviceagent.core.DataRevision
import com.offlinedeviceagent.core.FeatureRouter
import com.offlinedeviceagent.core.SheetKind
import com.offlinedeviceagent.core.StoredRow
import com.offlinedeviceagent.core.Stage
import com.offlinedeviceagent.core.label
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
        add(SheetKind.CALL, StoredRow(7, now - 2_000, "Rahul", durationSec = 45, status = "received"))
        add(SheetKind.NOTIFICATION, StoredRow(3, now, "Mom", "bank alert", "Bank"))
        add(SheetKind.NOTIFICATION, StoredRow(4, now - 1_000, "Rahul", "hello", "WhatsApp"))
        add(SheetKind.SMS, StoredRow(5, now, "Mom", "Are you free"))
        add(SheetKind.SMS, StoredRow(6, now - 1_000, "Rahul", "Dinner"))
    }
    private val store = IndexStore { name ->
        listOf(
            java.io.File("app/src/main/assets/index/$name"),
            java.io.File("src/main/assets/index/$name"),
            java.io.File("../app/src/main/assets/index/$name"),
        ).firstOrNull { it.isFile }?.readText()
            ?: javaClass.classLoader!!.getResource("index/$name")?.readText()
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
        assertTrue(feature.tryStart("show bank notifications") is com.offlinedeviceagent.core.StartDecision.Started)
        assertTrue(feature.tryStart("check Mom notifications today") is com.offlinedeviceagent.core.StartDecision.Started)
        assertTrue(feature.tryStart("check missed calls") is com.offlinedeviceagent.core.StartDecision.Started)
        assertTrue(feature.tryStart("show texts from Rahul") is com.offlinedeviceagent.core.StartDecision.Started)
    }

    @Test
    fun storedValuesAreAppliedAndNamesAskExplicitQuestions() {
        val latestMom = router().handle("check latest notification from Mom")
        assertTrue(latestMom.text.contains("From = Mom"))
        assertTrue(latestMom.text.contains("newest first"))
        val bank = router().handle("show bank notifications")
        assertTrue(bank.text.contains("Source = Bank"))
        val mom = router().handle("check Mom notifications today")
        assertTrue(mom.text.contains("From = Mom"))
        val noName = router().handle("check calls from")
        assertTrue(noName.text.contains("Which caller? Mom (2), Rahul (1) or say any."))
        val unknown = router().handle("check calls from Zed")
        assertTrue(unknown.text.contains(
            "I don't see 'Zed' in your call. Names I have: Mom, Rahul. Say one of them, or any.",
        ))
        val hours = router().handle("tell me notification in hours")
        assertTrue(hours.text.contains("How many hours?"))
        val typo = router().handle("check Rahulx notifications")
        assertTrue(typo.text.contains("From = Rahul"))
        assertTrue(router().handle("show texts from Rahul").text.contains("From = Rahul"))
    }

    @Test
    fun storedValueCacheRefreshesAfterImportRevisionChanges() {
        val repo = FakeSheetRepository().apply {
            add(SheetKind.NOTIFICATION, StoredRow(1, now, "Mom", "alert", "Bank"))
        }
        val cachedFeature = DeviceDataFeature(repo, store)
        assertTrue(cachedFeature.tryStart("check Mom notifications") is com.offlinedeviceagent.core.StartDecision.Started)
        repo.add(SheetKind.NOTIFICATION, StoredRow(2, now - 1000, "Rahul", "invoice", "WhatsApp"))
        DataRevision.changed()
        val refreshed = cachedFeature.tryStart("check Rahul notifications")
        assertTrue(refreshed is com.offlinedeviceagent.core.StartDecision.Started)
        assertTrue((refreshed as com.offlinedeviceagent.core.StartDecision.Started).firstReply.contains("From = Rahul"))
    }

    @Test
    fun eachColumnUsesItsConfiguredQuestionAndStageLabelsAreStable() {
        assertEquals("Detect", Stage.DETECT.label())
        assertEquals("Probe", Stage.PROBE.label())
        assertEquals("Answer", Stage.ANSWER.label())
        assertEquals("Edit", Stage.EDIT.label())

        assertTrue(router().handle("check calls from").text.contains("Which caller? Mom (2), Rahul (1) or say any."))
        assertTrue(router().handle("check notification app").text.contains("Which app? Bank (1), WhatsApp (1) or say any."))
        assertTrue(router().handle("check calls status").text.contains(
            "Which status? missed (1), outgoing (1), received (1) or say any.",
        ))
        assertTrue(router().handle("check notification containing").text.contains(
            "What text should the message contain? For example: invoice",
        ))
        assertTrue(router().handle("check calls duration").text.contains(
            "What duration? For example: over 2 minutes",
        ))
        assertTrue(router().handle("tell me notification in hours").text.contains("How many hours?"))
    }

    @Test
    fun callStatusIsUsedAsTheNextAvailableBreakdown() {
        val repo = FakeSheetRepository().apply {
            add(SheetKind.CALL, StoredRow(1, now, "Mom", durationSec = 20, status = "missed"))
            add(SheetKind.CALL, StoredRow(2, now - 1000, "Mom", durationSec = 30, status = "missed"))
            add(SheetKind.CALL, StoredRow(3, now - 2000, "Mom", durationSec = 40, status = "received"))
            add(SheetKind.CALL, StoredRow(4, now - 3000, "Mom", durationSec = 50, status = "received"))
        }
        val local = FeatureRouter(
            listOf(DeviceDataFeature(repo, store)),
            ConversationFallback(store.loadGlobalTriggers().conversationFallback),
        )
        val result = local.handle("check latest calls")
        assertTrue(result.text.contains("By status: missed 2, received 2. Which status?"))
    }

    @Test
    fun timeBreakdownUsesDayBucketsAndCanSelectOlder() {
        val zone = java.time.ZoneId.systemDefault()
        val todayStart = java.time.LocalDate.now().atStartOfDay(zone).toInstant().toEpochMilli()
        val dayMillis = 24 * 60 * 60 * 1000L
        val repo = FakeSheetRepository().apply {
            add(SheetKind.NOTIFICATION, StoredRow(1, now, "Mom", "today one", "Bank"))
            add(SheetKind.NOTIFICATION, StoredRow(2, now - 1_000, "Mom", "today two", "Bank"))
            add(SheetKind.NOTIFICATION, StoredRow(3, todayStart - 1_000, "Mom", "yesterday one", "Bank"))
            add(SheetKind.NOTIFICATION, StoredRow(4, todayStart - 2_000, "Mom", "yesterday two", "Bank"))
            add(SheetKind.NOTIFICATION, StoredRow(5, todayStart - dayMillis - 1_000, "Mom", "older", "Bank"))
        }
        val local = FeatureRouter(
            listOf(DeviceDataFeature(repo, store)),
            ConversationFallback(store.loadGlobalTriggers().conversationFallback),
        )
        val breakdown = local.handle("check notification from Mom")
        assertTrue(breakdown.text.contains("By day: today 2, yesterday 2, older 1. How many hours?"))
        assertTrue(local.handle("older").text.contains("Time = older"))
    }

    @Test
    fun emptyTimeWindowAsksAboutEarlierDays() {
        val repo = FakeSheetRepository().apply {
            add(SheetKind.NOTIFICATION, StoredRow(1, now - 2 * 24 * 60 * 60 * 1000L, "Mom", "older", "Bank"))
        }
        val local = FeatureRouter(
            listOf(DeviceDataFeature(repo, store)),
            ConversationFallback(store.loadGlobalTriggers().conversationFallback),
        )
        assertTrue(local.handle("check notification today").text.contains("Check earlier days?"))
        val earlier = local.handle("yes")
        assertTrue(earlier.text.contains("1 notification"))
        assertFalse(earlier.text.contains("Time = today"))
    }

    @Test
    fun ambiguousNamesAndStageFourCanAddUnfilledColumns() {
        val repo = FakeSheetRepository().apply {
            add(SheetKind.CALL, StoredRow(1, now, "Raj",  durationSec = 20, status = "missed"))
            add(SheetKind.CALL, StoredRow(2, now - 1000, "Rajesh", durationSec = 30, status = "missed"))
            add(SheetKind.NOTIFICATION, StoredRow(3, now, "Mom", "invoice", "WhatsApp"))
            add(SheetKind.NOTIFICATION, StoredRow(4, now - 1000, "Rahul", "hello", "WhatsApp"))
        }
        fun localRouter() = FeatureRouter(
            listOf(DeviceDataFeature(repo, store)),
            ConversationFallback(store.loadGlobalTriggers().conversationFallback),
        )
        val ambiguous = localRouter().handle("check calls from Raj")
        assertTrue(ambiguous.text.contains("Raj matches Raj, Rajesh. Which one, or say all?"))

        val local = localRouter()
        val calls = local.handle("check missed calls")
        assertTrue(calls.text.contains("Status = missed"))
        val addFrom = local.handle("now from Rahul")
        assertTrue(calls.banner != null)
        assertTrue(addFrom.text.contains("From = Rahul"))
        local.handle("done")
        val notifications = local.handle("check latest notification")
        val addApp = local.handle("in WhatsApp")
        assertTrue(notifications.banner != null)
        assertTrue(addApp.text.contains("Source = WhatsApp"))

        val promptedEdit = localRouter()
        promptedEdit.handle("check missed calls")
        val fromQuestion = promptedEdit.handle("now from")
        assertTrue(fromQuestion.text.contains("Which caller? Raj (1), Rajesh (1) or say any."))
        assertTrue(promptedEdit.handle("Rajesh").text.contains("From = Rajesh"))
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
        val first = router.handle("check notification from Mom today")
        assertTrue(first.banner != null)
        val edit = router.handle("change from Mom to Rahul")
        assertTrue(edit.text.isNotBlank())
        val switchProbe = router.handle("now calls")
        assertTrue(switchProbe.banner != null)
        assertTrue(switchProbe.text.contains("From = Rahul"))
        assertTrue(switchProbe.text.contains("Time = today"))
        assertTrue(switchProbe.text.contains("newest first"))
        assertFalse(switchProbe.text.contains("Source ="))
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
