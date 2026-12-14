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
        Modifier.fillMaxSize().padding(12.dp).verticalScroll(rememberScrollState()),
    ) {
        TextButton(onClick = onBack) { Text("Back") }
        Text(counts)
        Text("Notifications")
        notifications.forEach { Text(it) }
        Text("SMS")
        smsRows.forEach { Text(it) }
        Text("Calls")
        callRows.forEach { Text(it) }
        Text(permissionAndImportReport(context))
        Text("Engine decisions")
        decisions.forEach {
            Text("${it.stage} | ${it.matchedHeadings} | ${it.score} | ${it.filters} | ${it.rowCount} | ${it.elapsedMillis} ms")
        }
        TextButton(onClick = {
            val store = IndexStore { name ->
                context.assets.open("index/$name").bufferedReader().use { it.readText() }
            }
            val router = FeatureRouter(
                listOf(DeviceDataFeature(RoomSheetRepository(db.deviceDao()), store) {
                    decisions.add(0, it)
                    if (decisions.size > 100) decisions.removeAt(decisions.size - 1)
                }),
                ConversationFallback(store.loadGlobalTriggers().conversationFallback),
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
        sampleReplies.forEach { Text(it) }
        Text("Last crash")
        Text(CrashReporter.lastCrash(context))
        TextButton(onClick = {
            val report = buildReport(context, counts, decisions)
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Offline Device Agent report", report))
        }) { Text("Copy report") }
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
