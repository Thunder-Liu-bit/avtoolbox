package com.avtoolbox.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.avtoolbox.app.AVToolboxApp
import com.avtoolbox.app.model.Feature
import com.avtoolbox.app.ui.navigation.BottomTab
import com.avtoolbox.app.ui.screens.feature.FeatureScreen
import com.avtoolbox.app.ui.screens.feature.HandoffState
import com.avtoolbox.app.ui.screens.format.FormatScreen
import com.avtoolbox.app.ui.screens.home.HomeScreen
import com.avtoolbox.app.ui.screens.profile.ProfileScreen
import com.avtoolbox.app.ui.screens.works.WorksScreen
import com.avtoolbox.app.ui.theme.AVToolboxTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val settings = AVToolboxApp.instance.settingsRepository
            val useSystemTheme by settings.useSystemTheme.collectAsState(initial = true)
            val darkMode by settings.darkMode.collectAsState(initial = false)
            val themeColor by settings.themeColor.collectAsState(initial = 0xFFE53935.toInt())

            val dark = if (useSystemTheme) isSystemInDarkTheme() else darkMode

            AVToolboxTheme(
                darkTheme = dark,
                primary = Color(themeColor),
            ) {
                MainScaffold()
            }
        }
    }
}

@Composable
fun MainScaffold() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    // 跨功能传递待处理文件（视频提取音频 → 音频压缩）
    val handoff = remember { HandoffState() }

    Scaffold(
        bottomBar = {
            NavigationBar {
                BottomTab.entries.forEach { tab ->
                    val selected = currentRoute == tab.route
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                    )
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = BottomTab.HOME.route,
            modifier = Modifier.padding(padding),
        ) {
            composable(BottomTab.HOME.route) { HomeScreen(navController) }
            composable(BottomTab.WORKS.route) { WorksScreen() }
            composable(BottomTab.PROFILE.route) { ProfileScreen() }
            composable("format") { FormatScreen(onBack = { navController.popBackStack() }) }

            // 12 个通用功能页
            Feature.entries.filter { it.route != null && it != Feature.AUDIO_FORMAT }.forEach { feature ->
                composable(feature.route!!) {
                    FeatureScreen(
                        feature = feature,
                        handoff = handoff,
                        onBack = { navController.popBackStack() },
                        onNavigate = { route -> navController.navigate(route) },
                    )
                }
            }
        }
    }
}
