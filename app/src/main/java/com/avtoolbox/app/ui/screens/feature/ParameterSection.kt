package com.avtoolbox.app.ui.screens.feature

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.avtoolbox.app.ui.components.WatermarkEditorCanvas
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlin.math.roundToInt
import com.avtoolbox.app.model.Feature
import com.avtoolbox.app.ui.components.FormatExplainCard
import com.avtoolbox.app.util.FileUtil
import com.avtoolbox.app.util.formatDurationMs

/**
 * 各功能的参数控件区。按 feature 分派。
 */
@Composable
fun ParameterSection(feature: Feature, vm: FeatureViewModel, s: FeatureUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (feature) {
            Feature.AUDIO_COMPRESS -> CompressParams(vm, s)
            Feature.AUDIO_MIX -> MixParams(vm, s)
            Feature.AUDIO_CONCAT -> ConcatParams(vm, s)
            Feature.SPATIAL_AUDIO -> SpatialParams(vm, s)
            Feature.BLANK_AUDIO -> BlankParams(vm, s)
            Feature.VIDEO_COMPRESS -> VideoCompressParams(vm, s)
            Feature.VIDEO_EXTRACT_AUDIO -> VideoExtractParams(vm, s)
            Feature.VIDEO_CHANGE_BGM -> BgmParams(vm, s)
            Feature.VIDEO_TRIM -> TrimParams(vm, s)
            Feature.VIDEO_WATERMARK -> WatermarkParams(vm, s)
            Feature.ACCOMPANIMENT -> AccompanimentParams(s)
            Feature.AUDIO_REVERSE -> ExplainCard("音频倒放", "将音频倒序播放，输出继承原格式。")
            else -> {}
        }
    }
}

/**
 * 伴奏提取说明。
 *
 * 单声道源要特别提示：左右内容完全相同，没有"中置"可分离，
 * 相减只会得到静音 —— 这不是 bug，是原理限制。
 */
@Composable
private fun AccompanimentParams(s: FeatureUiState) {
    val mono = s.inputs.firstOrNull()?.audioSpec?.channels == 1
    if (mono) {
        ExplainCard(
            "⚠️ 这是单声道音频",
            "单声道的左右内容完全相同，没有可分离的\"居中\"成分，声道相减后会几乎没有声音。" +
                "请改用立体声（双声道）版本的源文件。"
        )
    } else {
        ExplainCard(
            "伴奏提取",
            "通过左右声道相减消除居中人声，适合人声居中混音的立体声歌曲。不是 AI 分离，" +
                "效果因源文件而异：混响重、人声偏侧的歌曲残留会较多。"
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
}

@Composable
private fun ExplainCard(title: String, text: String) {
    Card(modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---- 音频压缩 ----
@Composable
private fun CompressParams(vm: FeatureViewModel, s: FeatureUiState) {
    SectionTitle("压缩等级")
    val labels = listOf("轻微", "较轻度", "中等", "较强", "极强")
    Text("${labels[s.compressLevel]}（等级越高，体积越小）", style = MaterialTheme.typography.bodySmall)
    Slider(
        value = s.compressLevel.toFloat(),
        onValueChange = { vm.setCompressLevel(it.roundToInt().coerceIn(0, 4)) },
        valueRange = 0f..4f,
        steps = 3,
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = s.forceMp3, onCheckedChange = { vm.setForceMp3(it) })
        Text("输出为 MP3（不勾选则继承原格式）")
    }
    val ext = if (s.forceMp3) "mp3" else s.inputs.firstOrNull()?.name?.let { FileUtil.extension(it) } ?: "mp3"
    FormatExplainCard(format = if (ext in setOf("mp3", "m4a", "aac", "wav", "flac", "ogg")) ext else "mp3")
    ExplainCard("压缩规则", "处理完成后会比较体积：只有输出比原文件更小才会保存，否则不生成结果。")
}

// ---- 音频混音 ----
@Composable
private fun MixParams(vm: FeatureViewModel, s: FeatureUiState) {
    SectionTitle("输出时长")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = s.lengthModeLongest, onClick = { vm.setLengthModeLongest(true) }, label = { Text("最长音频") })
        FilterChip(selected = !s.lengthModeLongest, onClick = { vm.setLengthModeLongest(false) }, label = { Text("最短音频") })
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = s.loopShort, enabled = s.lengthModeLongest,
            onCheckedChange = { vm.setLoopShort(it) })
        Column {
            Text("较短音频循环播放（仅最长模式）")
            Text("最短模式下循环无意义，已自动禁用", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    FormatSelect(label = "保存格式", current = s.targetFormat,
        onSelect = { vm.setTargetFormat(it) })
    OutputNameField(s, vm)
}

// ---- 音频拼接 ----
@Composable
private fun ConcatParams(vm: FeatureViewModel, s: FeatureUiState) {
    SectionTitle("拼接模式")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = s.concatFast, onClick = { vm.setConcatFast(true) }, label = { Text("快速") })
        FilterChip(selected = !s.concatFast, onClick = { vm.setConcatFast(false) }, label = { Text("兼容") })
    }
    Text(
        if (s.concatFast) "快速：直接拼接、速度快，要求各音频编码一致；若裁剪了片段会自动改用兼容模式。" else "兼容：统一重编码后再拼接，支持不同格式与裁剪片段，速度较慢。",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FormatSelect(label = "保存格式", current = s.targetFormat, onSelect = { vm.setTargetFormat(it) })
    OutputNameField(s, vm)
}

// ---- 空间音频 ----
@Composable
private fun SpatialParams(vm: FeatureViewModel, s: FeatureUiState) {
    SectionTitle("输出时长")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = s.lengthModeLongest, onClick = { vm.setLengthModeLongest(true) }, label = { Text("最长音频") })
        FilterChip(selected = !s.lengthModeLongest, onClick = { vm.setLengthModeLongest(false) }, label = { Text("最短音频") })
    }
    FormatSelect(label = "保存格式", current = s.targetFormat, onSelect = { vm.setTargetFormat(it) })
    OutputNameField(s, vm)
    ExplainCard("空间音频说明", "将第一个音频下混合成左声道、第二个音频下混合成右声道，合成新的立体声；不是 HRTF 或 3D 环绕音效。较长模式会为较短一方补静音，不可循环。")
}

// ---- 生成空白音频 ----
@Composable
private fun BlankParams(vm: FeatureViewModel, s: FeatureUiState) {
    SectionTitle("时长（精确到毫秒）")
    var text by remember(s.blankDurationMs) { mutableStateOf((s.blankDurationMs / 1000.0).toString()) }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = { Text("秒，可填小数如 5.125") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(4.dp))
    Text("当前：${formatDurationMs(s.blankDurationMs)}", style = MaterialTheme.typography.bodySmall)
    androidx.compose.material3.Button(onClick = {
        val sec = text.toDoubleOrNull() ?: 0.0
        if (sec > 0) vm.setBlankDurationMs((sec * 1000).toLong())
    }) { Text("应用时长") }
    FormatSelect(label = "格式", current = s.targetFormat, onSelect = { vm.setTargetFormat(it) })
    ExplainCard("精度说明", "WAV 可严格按采样点生成到毫秒；MP3/AAC 等有损格式因帧对齐存在微小误差。")
}

// ---- 视频压缩 ----
@Composable
private fun VideoCompressParams(vm: FeatureViewModel, s: FeatureUiState) {
    SectionTitle("分辨率")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("original" to "原分辨率", "1080p" to "1080P", "720p" to "720P", "480p" to "480P").forEach { (v, l) ->
            FilterChip(selected = s.resolution == v, onClick = { vm.setResolution(v) }, label = { Text(l) })
        }
    }
    SectionTitle("视频码率：${s.videoBitrateK} kbps")
    Slider(value = s.videoBitrateK.toFloat(), onValueChange = { vm.setVideoBitrateK(it.roundToInt()) },
        valueRange = 500f..8000f, steps = 14)
    Text("码率越高画质越好、体积越大。输出继承原视频容器格式，只有体积变小才保存。",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// ---- 视频提取音频 ----
@Composable
private fun VideoExtractParams(vm: FeatureViewModel, s: FeatureUiState) {
    FormatSelect(label = "输出音频格式", current = s.outputAudioFormat, onSelect = { vm.setOutputAudioFormat(it) })
    FormatExplainCard(format = s.outputAudioFormat)
    ExplainCard("完成后", "提取成功后会询问是否继续压缩这段音频。")
}

// ---- 改视频背景音乐 ----
@Composable
private fun BgmParams(vm: FeatureViewModel, s: FeatureUiState) {
    SectionTitle("背景音乐音量：${(s.bgmVolume * 100).toInt()}%")
    Slider(value = s.bgmVolume, onValueChange = { vm.setBgmVolume(it) }, valueRange = 0f..1f)
    SectionTitle("原声音量：${(s.originalVolume * 100).toInt()}%")
    Slider(value = s.originalVolume, onValueChange = { vm.setOriginalVolume(it) }, valueRange = 0f..1f)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = s.loopBgm, onCheckedChange = { vm.setLoopBgm(it) })
        Text("音乐较短时循环播放")
    }
    ExplainCard("混合模式", "保留原声并与背景音乐混合，两者音量分别可调；输出继承原视频格式。")
}

// ---- 视频裁剪 ----
@Composable
private fun TrimParams(vm: FeatureViewModel, s: FeatureUiState) {
    val total = s.inputs.firstOrNull()?.durationMs ?: 0L
    if (total > 0) {
        SectionTitle("裁剪片段（拖动选择起止）")
        var range by remember(total) { mutableStateOf(s.trimStartMs.toFloat()..s.trimEndMs.toFloat().coerceAtMost(total.toFloat())) }
        androidx.compose.material3.RangeSlider(
            value = range,
            onValueChange = { range = it },
            onValueChangeFinished = { vm.setTrimRange(range.start.toLong(), range.endInclusive.toLong()) },
            valueRange = 0f..total.toFloat(),
        )
        Text("${formatDurationMs(range.start.toLong())} → ${formatDurationMs(range.endInclusive.toLong())}",
            style = MaterialTheme.typography.bodySmall)
    }
    ExplainCard(
        "说明",
        "按时间范围裁剪视频片段，输出继承原视频格式。采用流复制（不重新编码）：画质与源完全一致、速度很快、体积按裁剪时长比例缩小。由于只能从关键帧开始切，实际起止时刻可能有 1～2 秒误差。"
    )
}

// ---- 视频水印 ----
@Composable
private fun WatermarkParams(vm: FeatureViewModel, s: FeatureUiState) {
    val context = LocalContext.current

    SectionTitle("水印类型")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = s.watermarkType == "text", onClick = { vm.setWatermarkType("text") }, label = { Text("文字") })
        FilterChip(selected = s.watermarkType == "image", onClick = { vm.setWatermarkType("image") }, label = { Text("图片") })
    }

    // ---- 可视化编辑区：直接拖动水印摆位置 ----
    val video = s.inputs.firstOrNull { it.isVideo }
    if (video != null) {
        SectionTitle("拖动水印调整位置")
        WatermarkEditorCanvas(
            videoUri = video.uri,
            videoWidth = s.videoWidth,
            videoHeight = s.videoHeight,
            xPercent = s.watermarkXPercent,
            yPercent = s.watermarkYPercent,
            widthPercent = s.watermarkWidthPercent,
            watermarkText = if (s.watermarkType == "text") s.watermarkText else "",
            watermarkImageUri = s.watermarkImageUri,
            isImageType = s.watermarkType == "image",
            fontHeightPercent = s.watermarkFontPercent,
            fontColor = parseHexColor(s.watermarkColor),
            alpha = s.watermarkAlpha,
            onPositionChange = { x, y -> vm.setWatermarkPosition(x, y) },
            modifier = Modifier.padding(top = 4.dp),
        )
        Text(
            text = "位置：水平 ${(s.watermarkXPercent * 100).toInt()}% · 垂直 ${(s.watermarkYPercent * 100).toInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }

    if (s.watermarkType == "text") {
        OutlinedTextField(value = s.watermarkText, onValueChange = { vm.setWatermarkText(it) },
            label = { Text("水印文字") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = s.watermarkColor, onValueChange = { vm.setWatermarkColor(it) },
            label = { Text("颜色（#RRGGBB）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        SectionTitle("字号：视频高度的 ${(s.watermarkFontPercent * 100).toInt()}%")
        Slider(value = s.watermarkFontPercent, onValueChange = { vm.setWatermarkFontPercent(it) },
            valueRange = 0.01f..0.25f)
        SectionTitle("不透明度：${(s.watermarkAlpha * 100).toInt()}%")
        Slider(value = s.watermarkAlpha, onValueChange = { vm.setWatermarkAlpha(it) }, valueRange = 0f..1f)
    } else {
        // 图片水印素材：用系统文件选择器（DocumentsUI 内可直接从相册应用打开图片）
        val filePicker = rememberLauncherForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri: Uri? ->
            uri?.let {
                try {
                    context.contentResolver.takePersistableUriPermission(
                        it, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {
                }
                val name = FileUtil.queryDisplayName(context.contentResolver, it)
                vm.setWatermarkImage(it, name)
            }
        }

        // 已选图片的预览
        if (s.watermarkImageUri != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                AsyncImage(
                    model = s.watermarkImageUri,
                    contentDescription = "水印图片预览",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = s.watermarkImageName.ifBlank { "已选择图片" },
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "已作为水印素材",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        OutlinedButton(
            onClick = { filePicker.launch(arrayOf("image/*")) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (s.watermarkImageName.isBlank()) "选择水印图片" else "更换水印图片")
        }

        SectionTitle("水印大小：视频宽度的 ${(s.watermarkWidthPercent * 100).toInt()}%")
        Slider(
            value = s.watermarkWidthPercent,
            onValueChange = { vm.setWatermarkWidthPercent(it) },
            valueRange = 0.05f..0.8f,
        )
        SectionTitle("不透明度：${(s.watermarkAlpha * 100).toInt()}%")
        Slider(value = s.watermarkAlpha, onValueChange = { vm.setWatermarkAlpha(it) }, valueRange = 0f..1f)
    }
    ExplainCard(
        "说明",
        "在上方预览里拖动水印即可摆放位置（所见即所得）。文字水印可调颜色、字号、透明度；图片水印可调大小与透明度。输出继承原视频格式。"
    )
}

/** 把 #RRGGBB 解析成 Compose Color，失败时回退白色。 */
private fun parseHexColor(hex: String): androidx.compose.ui.graphics.Color {
    return try {
        val h = hex.removePrefix("#").take(6)
        androidx.compose.ui.graphics.Color(0xFF000000 or h.toLong(16))
    } catch (_: Exception) {
        androidx.compose.ui.graphics.Color.White
    }
}

// ---- 通用组件 ----

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun FormatSelect(label: String, current: String, onSelect: (String) -> Unit) {
    SectionTitle(label)
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf("mp3", "m4a", "wav", "flac", "ogg", "aac").forEach { fmt ->
            FilterChip(selected = current == fmt, onClick = { onSelect(fmt) }, label = { Text(fmt.uppercase()) })
        }
    }
}

@Composable
private fun OutputNameField(s: FeatureUiState, vm: FeatureViewModel) {
    if (s.inputs.size > 1) {
        OutlinedTextField(value = s.outputName, onValueChange = { vm.setOutputName(it) },
            label = { Text("输出文件名（可留空用默认值）") }, singleLine = true,
            modifier = Modifier.fillMaxWidth())
    }
}
