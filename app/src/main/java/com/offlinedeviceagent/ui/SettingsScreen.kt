package com.offlinedeviceagent.ui

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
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

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("retention", Context.MODE_PRIVATE) }
    var notification by remember { mutableStateOf(prefs.getInt("notification", 30).toString()) }
    var sms by remember { mutableStateOf(prefs.getInt("sms", 30).toString()) }
    var call by remember { mutableStateOf(prefs.getInt("call", 30).toString()) }
    var saved by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        TextButton(onClick = onBack) { Text("Back") }
        AppCard {
            Text("Retention days (0 keeps forever)", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(notification, { notification = it.filter(Char::isDigit) }, label = { Text("Notifications") })
            OutlinedTextField(sms, { sms = it.filter(Char::isDigit) }, label = { Text("SMS") })
            OutlinedTextField(call, { call = it.filter(Char::isDigit) }, label = { Text("Calls") })
            PrimaryButton("Save") {
                prefs.edit()
                    .putInt("notification", notification.toIntOrNull() ?: 30)
                    .putInt("sms", sms.toIntOrNull() ?: 30)
                    .putInt("call", call.toIntOrNull() ?: 30)
                    .apply()
                saved = "Saved"
            }
            Text(saved)
        }
    }
}
