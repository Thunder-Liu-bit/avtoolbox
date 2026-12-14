package com.avtoolbox.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// 默认主题色：红色系（接近参考 app 的浅色红）
val DefaultPrimary = Color(0xFFE53935)

@Composable
fun AVToolboxTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    primary: Color = DefaultPrimary,
    content: @Composable () -> Unit,
) {
    val light = lightColorScheme(
        primary = primary,
        onPrimary = Color.White,
        primaryContainer = blend(primary, Color.White, 0.82f),
        onPrimaryContainer = blend(primary, Color.Black, 0.30f),
        secondary = blend(primary, Color.Black, 0.20f),
    )
    val dark = darkColorScheme(
        primary = blend(primary, Color.White, 0.25f),
        onPrimary = Color.Black,
        primaryContainer = blend(primary, Color.Black, 0.35f),
        onPrimaryContainer = blend(primary, Color.White, 0.82f),
    )
    MaterialTheme(
        colorScheme = if (darkTheme) dark else light,
        content = content,
    )
}

/** 在两个颜色之间做线性混合，ratio 为 target 占比。 */
private fun blend(a: Color, b: Color, ratio: Float): Color {
    val r = a.red * (1 - ratio) + b.red * ratio
    val g = a.green * (1 - ratio) + b.green * ratio
    val bl = a.blue * (1 - ratio) + b.blue * ratio
    return Color(r, g, bl)
}
