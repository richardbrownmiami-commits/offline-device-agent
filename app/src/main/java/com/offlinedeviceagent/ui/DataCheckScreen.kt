package com.offlinedeviceagent.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.offlinedeviceagent.BuildConfig
import com.offlinedeviceagent.capture.CrashReporter
import com.offlinedeviceagent.capture.ImportStore
import com.offlinedeviceagent.core.ConversationFallback
import com.offlinedeviceagent.core.EngineDecision
import com.offlinedeviceagent.core.FeatureRouter
import com.offlinedeviceagent.data.DeviceDatabase
import com.offlinedeviceagent.data.RoomSheetRepository
import com.offlinedeviceagent.feature.devicedata.DeviceDataFeature
import com.offlinedeviceagent.feature.devicedata.IndexStore
import org.json.JSONObject
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun DataCheckScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { DeviceDatabase.get(context) }
    var counts by remember { mutableStateOf("Loading counts") }
    val notifications = remember { mutableStateListOf<String>() }
    val smsRows = remember { mutableStateListOf<String>() }
    val callRows = remember { mutableStateListOf<String>() }
    val decisions = remember { mutableStateListOf<EngineDecision>() }
    val sampleReplies = remember { mutableStateListOf<String>() }

    LaunchedEffect(Unit) {
        val dao = db.deviceDao()
        counts = "Notifications ${dao.notificationCount()} / SMS ${dao.smsCount()} / Calls ${dao.callCount()}"
        notifications += dao.newestNotifications(50).map {
            "${it.time} | ${it.fromName} | ${it.message} | ${it.sourceApp}"
        }
        smsRows += dao.newestSms(50).map { "${it.time} | ${it.fromName} | ${it.message}" }
        callRows += dao.newestCalls(50).map { "${it.time} | ${it.fromName} | ${it.durationSec} | ${it.status}" }
    }

    Column(
        Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
    ) {
        TextButton(onClick = onBack) { Text("Back") }
        AppCard {
            Text(counts)
            androidx.compose.foundation.layout.Row(
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                StatusChip("SMS", permissionStatus(context, Manifest.permission.READ_SMS))
                StatusChip("Calls", permissionStatus(context, Manifest.permission.READ_CALL_LOG))
                StatusChip("Contacts", permissionStatus(context, Manifest.permission.READ_CONTACTS))
            }
            Text(permissionAndImportReport(context))
        }
        AppCard {
            Text("Notifications", style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
                StatusChip("Rows", notifications.size.toString())
            notifications.forEach { Text(it) }
        }
        AppCard {
            Text("SMS", style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
            smsRows.forEach { Text(it) }
        }
        AppCard {
            Text("Calls", style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
            callRows.forEach { Text(it) }
        }
        AppCard {
            Text("Engine decisions", style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
            decisions.forEach {
                Text("${it.stage} | ${it.matchedHeadings} | ${it.score} | ${it.filters} | ${it.rowCount} | ${it.elapsedMillis} ms")
            }
        }
        TextButton(onClick = {
            scope.launch {
                val (replies, newDecisions) = withContext(Dispatchers.Default) {
                    val questions = JSONObject(
                        context.assets.open("index/chat.json").bufferedReader().use { it.readText() },
                    ).getJSONArray("dataCheckSamples")
                    val output = mutableListOf<String>()
                    val recorded = mutableListOf<EngineDecision>()
                    (0 until questions.length()).forEach { index ->
                        val question = questions.getString(index)
                        val store = IndexStore { name ->
                            context.assets.open("index/$name").bufferedReader().use { it.readText() }
                        }
                        val router = FeatureRouter(
                            listOf(
                                DeviceDataFeature(
                                    RoomSheetRepository(db.deviceDao()),
                                    store,
                                    recordDecision = { recorded += it },
                                ),
                            ),
                            ConversationFallback(store.loadGlobalTriggers().conversationFallback),
                        )
                        output += "$question\n${router.handle(question).text}"
                    }
                    output to recorded
                }
                sampleReplies.clear()
                sampleReplies.addAll(replies)
                decisions.addAll(0, newDecisions)
                while (decisions.size > 100) decisions.removeAt(decisions.size - 1)
            }
        }) { Text("Run sample questions") }
        AppCard {
            sampleReplies.forEach { Text(it) }
            Text("Last crash", style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
            Text(CrashReporter.lastCrash(context))
            PrimaryButton("Copy report") {
                val report = buildReport(context, counts, decisions)
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Offline Device Agent report", report))
            }
        }
    }
}

private fun permissionAndImportReport(context: Context): String {
    return "SMS ${permissionStatus(context, Manifest.permission.READ_SMS)}; " +
        "calls ${permissionStatus(context, Manifest.permission.READ_CALL_LOG)}; " +
        "contacts ${permissionStatus(context, Manifest.permission.READ_CONTACTS)}; " +
        "import ${ImportStore.persistedImportStatus(context)}"
}

private fun permissionStatus(context: Context, permission: String): String =
    if (androidx.core.content.ContextCompat.checkSelfPermission(context, permission) ==
        PackageManager.PERMISSION_GRANTED
    ) "granted" else "not granted"

private fun buildReport(
    context: Context,
    counts: String,
    decisions: List<EngineDecision>,
): String {
    val abi = android.os.Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
    val decisionsText = decisions.take(100).joinToString("\n") {
        "${it.stage}|${it.matchedHeadings}|${it.score}|${it.rowCount}|${it.elapsedMillis}ms"
    }
    val hasCrash = CrashReporter.lastCrash(context).isNotBlank()
    return buildString {
        append("App version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n")
        append("Device model: ${Build.MODEL}\n")
        append("Android version: ${Build.VERSION.RELEASE}\n")
        append("ABI: $abi\n")
        append("Counts: $counts\n")
        append(permissionAndImportReport(context)).append('\n')
        append("Last decisions:\n").append(decisionsText).append('\n')
        append("Last crash recorded: ").append(hasCrash)
    }
}
