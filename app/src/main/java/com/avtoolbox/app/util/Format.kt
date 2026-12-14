package com.avtoolbox.app.util

import java.util.Locale

/**
 * 字节数格式化为可读大小。
 *
 * 单位口径与 Android 系统（文件管理器、存储设置）保持一致：1000 进制。
 * 早期版本用 1024 进制，导致同一个文件在作品集显示 64.0 MB、
 * 在系统文件管理显示 67.16 MB，用户会误以为是两个不同的文件。
 */
fun formatSize(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val kb = 1000.0
    val mb = kb * 1000
    val gb = mb * 1000
    return when {
        bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
        bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.US, "%.1f KB", bytes / kb)
        else -> "$bytes B"
    }
}

/** 毫秒格式化为 mm:ss 或 hh:mm:ss。 */
fun formatDuration(ms: Long): String {
    if (ms <= 0) return "00:00"
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

/** 精确到毫秒的时长格式 mm:ss.SSS。 */
fun formatDurationMs(ms: Long): String {
    val minutes = ms / 60000
    val seconds = (ms % 60000) / 1000
    val millis = ms % 1000
    return String.format(Locale.US, "%02d:%02d.%03d", minutes, seconds, millis)
}
