package com.offlinedeviceagent.feature.devicedata

import com.offlinedeviceagent.core.StartDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

class IsolationTest {
    private val store = IndexStore { name ->
        val file = listOf(
            File("app/src/main/assets/index/$name"),
            File("src/main/assets/index/$name"),
            File("../app/src/main/assets/index/$name"),
        ).firstOrNull { it.isFile }
        if (file != null) file.readText()
        else javaClass.classLoader!!.getResource("index/$name")?.readText()
            ?: error("Missing test asset index/$name")
    }

    @Test
    fun ordinarySentencesDoNoDatabaseReads() {
        val fake = FakeSheetRepository()
        val feature = DeviceDataFeature(fake, store)
        val sentences = listOf(
            "any", "yes", "now calls", "only missed", "latest", "done", "ok", "new",
            "Rahul", "today", "4", "WhatsApp", "i check my mom calls", "check mom today",
            "calls", "hello", "text", "sms", "notifications", "alert", "yesterday",
            "from", "by", "sender", "who", "missed", "received", "outgoing",
            "rejected", "blocked", "voicemail", "duration", "minutes", "seconds",
            "containing", "saying", "bank", "recent", "previous", "week",
            "earlier", "all", "skip", "stop", "not", "don't", "switch to messages",
            "I only missed the newest calls", "Rahul sent an invoice in WhatsApp",
            "I may show the texts from Mom", "please find the app notifications",
            "can you check any messages today", "the call duration was two minutes",
            "I said not to show alerts", "only display the latest messages",
            "we talked about missed calls yesterday", "the source was WhatsApp",
            "maybe show texts containing invoice", "I want calls by Mom",
            "was the notification from the bank app", "there are no incoming calls",
            "all messages were read today", "the sender name is Rahul",
            "show status and duration", "I want to hear about app alerts",
            "my phone received a message", "calls from Mom are recent",
            "the text was sent yesterday", "notifications containing a receipt",
            "I don't want to check calls", "which app sent this alert",
            "the call was outgoing", "messages about dinner",
            "the call lasted five minutes", "today's texts from Rahul",
            "skip the latest notification", "we received an SMS",
            "find the previous calls", "remove the sender filter",
            "any time is fine", "I might show only missed notifications",
            "this week had several calls", "the app name is Bank",
            "message text included invoice", "I check my calendar reminders",
        )
        sentences.forEach { sentence ->
            assertEquals(
                "Ordinary sentence should not start: $sentence",
                StartDecision.NoMatch,
                feature.tryStart(sentence),
            )
        }
        assertEquals(0, fake.readCount)
    }

    @Test
    fun sourceScanDoesNotAllowSessionVocabularyInCoreOrStageOne() {
        val forbidden = listOf(
            "any", "skip", "all", "now calls", "only missed", "latest",
            "done", "ok", "Rahul", "WhatsApp",
        )
        val roots = listOf(
            File("src/main/java/com/offlinedeviceagent/core"),
            File("src/main/java/com/offlinedeviceagent/feature/devicedata/Stage1Gate.kt"),
            File("src/main/java/com/offlinedeviceagent/ui"),
        )
        roots.forEach { root ->
            val files = if (root.isDirectory) root.walkTopDown().filter { it.extension == "kt" } else sequenceOf(root)
            files.forEach { file ->
                val text = file.readText().lowercase()
                forbidden.forEach { word ->
                    assertFalse(
                        "${file.path} references session vocabulary '$word'",
                        text.contains("\"${word.lowercase()}\""),
                    )
                }
            }
        }
    }
}
