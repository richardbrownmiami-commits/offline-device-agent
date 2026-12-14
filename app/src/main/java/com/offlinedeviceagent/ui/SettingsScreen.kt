package com.offlinedeviceagent.ui

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("retention", Context.MODE_PRIVATE) }
    var notification by remember { mutableStateOf(prefs.getInt("notification", 30).toString()) }
    var sms by remember { mutableStateOf(prefs.getInt("sms", 30).toString()) }
    var call by remember { mutableStateOf(prefs.getInt("call", 30).toString()) }
    var saved by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onBack) { Text("Back") }
        Text("Settings", style = MaterialTheme.typography.titleLarge)
        SectionCard("Retention") {
            Text("Retention days (0 keeps forever)", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(notification, { notification = it.filter(Char::isDigit) }, label = { Text("Notifications") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(sms, { sms = it.filter(Char::isDigit) }, label = { Text("SMS") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(call, { call = it.filter(Char::isDigit) }, label = { Text("Calls") }, modifier = Modifier.fillMaxWidth())
            androidx.compose.material3.Button(onClick = {
                prefs.edit()
                    .putInt("notification", notification.toIntOrNull() ?: 30)
                    .putInt("sms", sms.toIntOrNull() ?: 30)
                    .putInt("call", call.toIntOrNull() ?: 30)
                    .apply()
                saved = "Saved"
            }) { Text("Save") }
            if (saved.isNotBlank()) StatusChip(saved, StatusKind.Success)
        }
    }
}
