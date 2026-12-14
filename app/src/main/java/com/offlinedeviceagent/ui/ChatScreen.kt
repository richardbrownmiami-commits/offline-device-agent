package com.offlinedeviceagent.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.offlinedeviceagent.core.ConversationFallback
import com.offlinedeviceagent.core.EngineDecision
import com.offlinedeviceagent.core.FeatureRouter
import com.offlinedeviceagent.data.DeviceDatabase
import com.offlinedeviceagent.data.RoomSheetRepository
import com.offlinedeviceagent.feature.devicedata.DeviceDataFeature
import com.offlinedeviceagent.feature.devicedata.IndexStore

@Composable
fun ChatScreen(
    onDataCheck: () -> Unit,
    onSetup: () -> Unit,
    onSettings: () -> Unit,
) {
    val context = LocalContext.current
    val messages = remember { mutableStateListOf<String>() }
    val decisions = remember { mutableStateListOf<EngineDecision>() }
    var input by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }
    val router = remember {
        val dao = DeviceDatabase.get(context).deviceDao()
        val repository = RoomSheetRepository(dao)
        val store = IndexStore { name ->
            context.assets.open("index/$name").bufferedReader().use { it.readText() }
        }
        FeatureRouter(
            features = listOf(DeviceDataFeature(repository, store, recordDecision = {
                decisions.add(0, it)
                if (decisions.size > 100) decisions.removeAt(decisions.size - 1)
            })),
            fallback = ConversationFallback(store.loadGlobalTriggers().conversationFallback),
        )
    }
    var banner by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text("Offline Device Agent", modifier = Modifier.weight(1f))
            Box {
                TextButton(onClick = { menuOpen = true }) { Text("Menu") }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("Setup") }, onClick = { menuOpen = false; onSetup() })
                    DropdownMenuItem(text = { Text("Settings") }, onClick = { menuOpen = false; onSettings() })
                    DropdownMenuItem(text = { Text("Data check") }, onClick = { menuOpen = false; onDataCheck() })
                }
            }
        }
        banner?.let {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text(it, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    val result = router.cancel()
                    messages += result.text
                    banner = null
                }) { Text("Cancel") }
            }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
        ) {
            messages.forEach { message -> Text(message, modifier = Modifier.padding(vertical = 4.dp)) }
        }
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Message") },
            singleLine = true,
        )
        TextButton(
            onClick = {
                val text = input.trim()
                if (text.isNotEmpty()) {
                    val result = router.handle(text)
                    messages += text
                    messages += result.text
                    banner = result.banner?.let { "${it.sheetName}\n${it.activeFilters}" }
                    input = ""
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Send") }
    }
}
