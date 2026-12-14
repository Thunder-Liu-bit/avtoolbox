package com.avtoolbox.app.ui.screens.feature

import android.net.Uri

/**
 * 跨功能页面传递的"待处理文件"。
 * 例如：视频提取音频完成后点"去压缩"，把提取结果交给音频压缩页自动导入。
 */
class HandoffState {
    var pendingUri: Uri? = null
    var pendingName: String = ""
    var pendingDurationMs: Long = 0L

    fun set(uri: Uri, name: String, durationMs: Long) {
        pendingUri = uri
        pendingName = name
        pendingDurationMs = durationMs
    }

    fun consume(): Triple<Uri, String, Long>? {
        val uri = pendingUri ?: return null
        pendingUri = null
        return Triple(uri, pendingName, pendingDurationMs)
    }
}
