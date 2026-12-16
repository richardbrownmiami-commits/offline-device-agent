package com.offlinedeviceagent.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.core.app.NotificationManagerCompat
import com.offlinedeviceagent.capture.ImportStore
import kotlinx.coroutines.launch

@Composable
fun SetupScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var smsStatus by remember { mutableStateOf(permissionStatus(context, Manifest.permission.READ_SMS)) }
    var callStatus by remember { mutableStateOf(permissionStatus(context, Manifest.permission.READ_CALL_LOG)) }
    var contactStatus by remember { mutableStateOf(permissionStatus(context, Manifest.permission.READ_CONTACTS)) }
    var importStatus by remember { mutableStateOf(ImportStore.persistedImportStatus(context)) }
    val smsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        smsStatus = permissionStatus(context, Manifest.permission.READ_SMS)
    }
    val callPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        callStatus = permissionStatus(context, Manifest.permission.READ_CALL_LOG)
    }
    val contactPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        contactStatus = permissionStatus(context, Manifest.permission.READ_CONTACTS)
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onBack) { Text("Back") }
        Text("Setup", style = MaterialTheme.typography.titleLarge)
        SectionCard("Permissions") {
            RowStatus("SMS", smsStatus)
            TextButton(onClick = { smsPermission.launch(Manifest.permission.READ_SMS) }) { Text("Grant SMS") }
            RowStatus("Call log", callStatus)
            TextButton(onClick = { callPermission.launch(Manifest.permission.READ_CALL_LOG) }) { Text("Grant call log") }
            RowStatus("Contacts", contactStatus)
            TextButton(onClick = { contactPermission.launch(Manifest.permission.READ_CONTACTS) }) { Text("Grant contacts") }
            RowStatus("Notification access", if (notificationAccess(context)) "enabled" else "disabled")
            TextButton(onClick = {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }) { Text("Open Notification access") }
        }
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val batteryExempt = powerManager.isIgnoringBatteryOptimizations(context.packageName)
        SectionCard("Background access") {
            RowStatus("Battery optimization", if (batteryExempt) "exempt" else "not exempt")
            TextButton(onClick = {
                context.startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                        .setData(Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }) { Text("Request battery exemption") }
            Text("Android can remove app permissions after extended periods of not using the app. Review it under App info > Permissions.", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }) { Text("Open unused-app permission settings") }
        }
        SectionCard("Import") {
            StatusChip(importStatus, if (importStatus.startsWith("Import error")) StatusKind.Error else StatusKind.Success)
            TextButton(onClick = {
                scope.launch {
                    importStatus = ImportStore.import(context).message
                }
            }) { Text("Import now") }
        }
    }
}

@Composable
private fun RowStatus(label: String, status: String) {
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        StatusChip(status, if (status in listOf("granted", "enabled", "exempt")) StatusKind.Success else StatusKind.Warning)
    }
}

private fun permissionStatus(context: Context, permission: String): String =
    if (androidx.core.content.ContextCompat.checkSelfPermission(context, permission) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED
    ) "granted" else "not granted"

private fun notificationAccess(context: Context): Boolean =
    NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
