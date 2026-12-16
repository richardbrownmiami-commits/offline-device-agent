package com.offlinedeviceagent.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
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
import kotlinx.coroutines.launch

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
        Modifier.fillMaxSize().systemBarsPadding().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextButton(onClick = onBack) { Text("Back") }
        Text("Data check", style = MaterialTheme.typography.titleLarge)
        SectionCard("Stored data · $counts") {
            TableSection("Notifications", notifications)
            TableSection("SMS", smsRows)
            TableSection("Calls", callRows)
        }
        SectionCard("Permissions and import") {
            Text(permissionAndImportReport(context), style = MaterialTheme.typography.bodySmall)
        }
        SectionCard("Sample questions") {
            Button(onClick = {
                val store = IndexStore { name ->
                    context.assets.open("index/$name").bufferedReader().use { it.readText() }
                }
                val router = FeatureRouter(
                    listOf(
                        DeviceDataFeature(
                            repository = RoomSheetRepository(db.deviceDao()),
                            indexStore = store,
                            recordDecision = { decision ->
                                decisions.add(0, decision)
                                if (decisions.size > 100) decisions.removeAt(decisions.size - 1)
                            },
                        ),
                    ),
                    ConversationFallback(),
                )
                sampleReplies.clear()
                listOf(
                    "check latest notification from mom",
                    "show missed calls",
                    "tell me notification in hours",
                    "check calls",
                    "check mom today",
                    "check sms from mom",
                    "check notifications today",
                    "check outgoing calls latest",
                ).forEach { sampleReplies += "${it}\n${router.handle(it).text}" }
            }) { Text("Run sample questions") }
            sampleReplies.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
        SectionCard("Engine decisions") {
            decisions.forEach {
                Text(
                    "${it.stage} | ${it.matchedHeadings} | ${it.score} | ${it.filters} | ${it.rowCount} | ${it.elapsedMillis} ms",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        SectionCard("Last crash") {
            val crash = CrashReporter.lastCrash(context)
            StatusChip(if (crash.startsWith("No crash")) "No crash recorded" else "Crash captured", if (crash.startsWith("No crash")) StatusKind.Success else StatusKind.Error)
            Text(crash, style = MaterialTheme.typography.bodySmall)
        }
        Button(onClick = {
            val report = buildReport(context, counts, decisions)
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Offline Device Agent report", report))
        }, modifier = Modifier.fillMaxWidth()) { Text("Copy report") }
    }
}

@Composable
private fun TableSection(title: String, rows: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        rows.forEach { row ->
            DataTableRow(row.split(" | "))
        }
        if (rows.isEmpty()) Text("No rows stored.", style = MaterialTheme.typography.bodySmall)
    }
}

private fun permissionAndImportReport(context: Context): String {
    fun status(permission: String) =
        if (androidx.core.content.ContextCompat.checkSelfPermission(context, permission) ==
            PackageManager.PERMISSION_GRANTED
        ) "granted" else "not granted"
    return "SMS ${status(Manifest.permission.READ_SMS)}; calls ${status(Manifest.permission.READ_CALL_LOG)}; " +
        "contacts ${status(Manifest.permission.READ_CONTACTS)}; import ${ImportStore.persistedImportStatus(context)}"
}

private fun buildReport(
    context: Context,
    counts: String,
    decisions: List<EngineDecision>,
): String {
    val abi = android.os.Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
    val decisionsText = decisions.take(100).joinToString("\n") {
        "${it.stage}|${it.matchedHeadings}|${it.score}|${it.filters}|${it.rowCount}|${it.elapsedMillis}ms"
    }
    val crash = CrashReporter.lastCrash(context)
    return buildString {
        append("App version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n")
        append("Device model: ${Build.MODEL}\n")
        append("Android version: ${Build.VERSION.RELEASE}\n")
        append("ABI: $abi\n")
        append("Counts: $counts\n")
        append(permissionAndImportReport(context)).append('\n')
        append("Last decisions:\n").append(decisionsText).append('\n')
        append("Last crash:\n").append(crash)
    }
}
