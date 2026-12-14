package com.offlinedeviceagent.feature.devicedata

import com.offlinedeviceagent.core.ConversationFallback
import com.offlinedeviceagent.core.FeatureRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

class IsolationTest {
    private val store = IndexStore { name ->
        val file = File("src/test/resources/index/$name")
        if (file.exists()) file.readText()
        else javaClass.classLoader!!.getResource("index/$name")?.readText()
            ?: error("Missing test asset index/$name")
    }

    @Test
    fun ordinarySentencesDoNoDatabaseReads() {
        val fake = FakeSheetRepository()
        val router = FeatureRouter(
            listOf(DeviceDataFeature(fake, store)),
            ConversationFallback(),
        )
        val sentences = listOf(
            "any", "yes", "now calls", "only missed", "latest", "done", "ok", "new",
            "Rahul", "today", "4", "WhatsApp", "i check my mom calls", "check mom today",
            "calls", "hello", "text", "sms", "notifications", "alert", "yesterday",
            "from", "by", "sender", "who", "missed", "received", "outgoing",
            "rejected", "blocked", "voicemail", "duration", "minutes", "seconds",
            "containing", "saying", "bank", "recent", "previous", "week",
            "earlier", "all", "skip", "stop", "not", "don't", "switch to messages",
        )
        sentences.forEach { router.handle(it) }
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
                val uiVocabularyTypes = listOf(
                    "DeviceDataSession",
                    "SessionIndex",
                    "SessionVocabulary",
                    "Stage2Vocabulary",
                    "Stage3Vocabulary",
                    "Stage4Vocabulary",
                )
                File("src/main/java/com/offlinedeviceagent/ui").walkTopDown()
                    .filter { it.extension == "kt" }
                    .forEach { file ->
                        val source = file.readText()
                        uiVocabularyTypes.forEach { type ->
                            assertFalse("${file.path} references session vocabulary type $type", source.contains(type))
                        }
                    }
            }
        }
    }
}
