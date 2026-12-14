package com.avtoolbox.app.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Person
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 底部三个主菜单。
 */
enum class BottomTab(
    val label: String,
    val icon: ImageVector,
    val route: String,
) {
    HOME("首页", Icons.Filled.Home, "home"),
    WORKS("作品集", Icons.Filled.History, "works"),
    PROFILE("个人中心", Icons.Filled.Person, "profile"),
}
