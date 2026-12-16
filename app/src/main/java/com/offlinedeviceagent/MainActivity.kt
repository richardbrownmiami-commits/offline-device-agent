package com.offlinedeviceagent

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.core.view.WindowCompat
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.offlinedeviceagent.ui.ChatScreen
import com.offlinedeviceagent.ui.DataCheckScreen
import com.offlinedeviceagent.ui.SettingsScreen
import com.offlinedeviceagent.ui.SetupScreen
import com.offlinedeviceagent.ui.theme.AgentTheme
import androidx.lifecycle.lifecycleScope
import com.offlinedeviceagent.capture.ImportStore
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        lifecycleScope.launch { ImportStore.import(this@MainActivity) }
        setContent {
            AgentTheme {
                val dark = isSystemInDarkTheme()
                val systemBarColor = MaterialTheme.colorScheme.background.toArgb()
                SideEffect {
                    window.statusBarColor = systemBarColor
                    window.navigationBarColor = systemBarColor
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = !dark
                        isAppearanceLightNavigationBars = !dark
                    }
                }
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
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
}
