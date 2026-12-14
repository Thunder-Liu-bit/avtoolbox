package com.avtoolbox.app.model

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 13 个功能定义。order 决定首页展示顺序。
 *
 * [description] 描述的是「这个功能能干什么、有哪些值得注意的设定」，
 * 而不是同义反复的标题复述——首页图标很小，一句话要能提供真实信息。
 */
enum class Feature(
    val title: String,
    val description: String,
    val category: Category,
    val order: Int,
    val route: String?,
    val icon: ImageVector,
) {
    AUDIO_COMPRESS(
        "音频压缩", "5 档压缩等级 · 可转 MP3 · 变不小则不保存",
        Category.AUDIO, 1, "audio_compress", Icons.Filled.VolumeDown
    ),
    AUDIO_MIX(
        "音频混音", "多段混合 · 可循环短音频 · 原声与新声可调",
        Category.AUDIO, 2, "audio_mix", Icons.Filled.GraphicEq
    ),
    AUDIO_FORMAT(
        "音频格式转换", "MP3 / M4A / WAV / FLAC / OGG / AAC",
        Category.AUDIO, 3, "format", Icons.Filled.Audiotrack
    ),
    ACCOMPANIMENT(
        "伴奏提取", "立体声消人声 · 非 AI 分离",
        Category.AUDIO, 4, "accompaniment", Icons.Filled.RecordVoiceOver
    ),
    AUDIO_CONCAT(
        "音频拼接", "快速 / 兼容双模式 · 可裁剪片段",
        Category.AUDIO, 5, "audio_concat", Icons.Filled.ContentCut
    ),
    AUDIO_REVERSE(
        "音频倒放", "整体倒序 · 继承原格式",
        Category.AUDIO, 6, "audio_reverse", Icons.Filled.Loop
    ),
    SPATIAL_AUDIO(
        "空间音频", "双音频分置左右声道",
        Category.AUDIO, 7, "spatial_audio", Icons.Filled.SurroundSound
    ),
    BLANK_AUDIO(
        "生成空白音频", "时长精确到毫秒 · 多格式",
        Category.AUDIO, 8, "blank_audio", Icons.Filled.HighQuality
    ),

    VIDEO_COMPRESS(
        "视频压缩", "选分辨率与码率 · 未变小不保存",
        Category.VIDEO, 1, "video_compress", Icons.Filled.Videocam
    ),
    VIDEO_EXTRACT_AUDIO(
        "视频提取音频", "可转 MP3/M4A · 完成后可接着压缩",
        Category.VIDEO, 2, "video_extract_audio", Icons.Filled.MusicNote
    ),
    VIDEO_CHANGE_BGM(
        "改视频背景音乐", "原声与 BGM 混合 · 各自音量可调",
        Category.VIDEO, 3, "video_change_bgm", Icons.Filled.VolumeUp
    ),
    VIDEO_TRIM(
        "视频裁剪", "拖动选取起止时刻",
        Category.VIDEO, 4, "video_trim", Icons.Filled.ContentCut
    ),
    VIDEO_WATERMARK(
        "视频加水印", "文字或图片 · 颜色字号透明度可调",
        Category.VIDEO, 5, "video_watermark", Icons.Filled.AutoAwesome
    ),
    ;

    enum class Category(val label: String) {
        AUDIO("音频工具"),
        VIDEO("视频工具"),
    }
}
