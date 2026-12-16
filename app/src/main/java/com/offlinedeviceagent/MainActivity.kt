package com.offlinedeviceagent

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.offlinedeviceagent.ui.AppTheme
import com.offlinedeviceagent.ui.ChatScreen
import com.offlinedeviceagent.ui.DataCheckScreen
import com.offlinedeviceagent.ui.SettingsScreen
import com.offlinedeviceagent.ui.SetupScreen
import androidx.lifecycle.lifecycleScope
import com.offlinedeviceagent.capture.ImportStore
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val isDark = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isDark
            isAppearanceLightNavigationBars = !isDark
        }
        lifecycleScope.launch { ImportStore.import(this@MainActivity) }
        setContent {
            AppTheme {
                val nav = rememberNavController()
                NavHost(navController = nav, startDestination = "chat") {
                    composable("chat") { ChatScreen(onDataCheck = { nav.navigate("data") }, onSetup = { nav.navigate("setup") }, onSettings = { nav.navigate("settings") }) }
                    composable("setup") { SetupScreen(onBack = { nav.popBackStack() }) }
                    composable("settings") { SettingsScreen(onBack = { nav.popBackStack() }) }
                    composable("data") { DataCheckScreen(onBack = { nav.popBackStack() }) }
                }
            }
        }
    }
}
