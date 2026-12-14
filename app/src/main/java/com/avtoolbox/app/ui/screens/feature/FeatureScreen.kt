package com.avtoolbox.app.ui.screens.feature

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.avtoolbox.app.media.OutputSaver
import com.avtoolbox.app.model.Feature
import com.avtoolbox.app.ui.components.AudioPreviewPlayer
import com.avtoolbox.app.ui.components.FormatExplainCard
import com.avtoolbox.app.ui.components.MediaImportSection
import com.avtoolbox.app.ui.components.SourceFileInfoCard
import com.avtoolbox.app.util.FileUtil
import com.avtoolbox.app.util.formatDuration
import com.avtoolbox.app.util.formatDurationMs
import com.avtoolbox.app.util.formatSize
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FeatureScreen(
    feature: Feature,
    handoff: HandoffState? = null,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit,
) {
    val vm: FeatureViewModel = viewModel()
    val s by vm.uiState.collectAsState()

    // 首次进入初始化 feature
    androidx.compose.runtime.LaunchedEffect(feature) { vm.initFeature(feature) }

    // 若是从其他功能转入的待处理文件（如提取音频 → 压缩），自动导入
    androidx.compose.runtime.LaunchedEffect(feature) {
        if (feature == Feature.AUDIO_COMPRESS && handoff != null) {
            handoff.consume()?.let { (uri, name, duration) ->
                vm.clearSources()
                vm.addSource(uri, name, 0L, duration, false)
            }
        }
    }

    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()

    // 处理完成时自动滚动到底部，让用户看到结果与后续操作
    androidx.compose.runtime.LaunchedEffect(s.resultMessage, s.isProcessing) {
        if (!s.isProcessing && s.resultMessage != null) {
            coroutineScope.launch {
                kotlinx.coroutines.delay(150)
                scrollState.animateScrollTo(scrollState.maxValue)
            }
        }
    }

    val isVideoFeature = feature in setOf(
        Feature.VIDEO_COMPRESS, Feature.VIDEO_EXTRACT_AUDIO, Feature.VIDEO_CHANGE_BGM,
        Feature.VIDEO_TRIM, Feature.VIDEO_WATERMARK
    )
    val kind = if (isVideoFeature) "video" else "audio"
    val singleInput = feature in setOf(
        Feature.AUDIO_COMPRESS, Feature.ACCOMPANIMENT, Feature.AUDIO_REVERSE,
        Feature.VIDEO_COMPRESS, Feature.VIDEO_EXTRACT_AUDIO, Feature.VIDEO_TRIM,
        Feature.VIDEO_WATERMARK
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(feature.title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 功能说明
            Text(
                text = feature.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // 导入区（改 BGM 双源专门组件；空白音频无需导入；其余用通用导入）
            when {
                feature == Feature.VIDEO_CHANGE_BGM -> BgmSourceSection(vm, s)
                feature == Feature.BLANK_AUDIO -> { /* 无需导入文件 */ }
                else -> MediaImportSection(
                    kind = kind,
                    label = if (isVideoFeature) "选择视频文件" else "选择音频文件",
                    allowMultiple = !singleInput,
                    onPicked = { uri, name, size, dur ->
                        if (singleInput) vm.clearSources()
                        vm.addSource(uri, name, size, dur, isVideoFeature)
                    },
                )
            }

            // 已导入文件列表
            s.inputs.forEachIndexed { index, sf ->
                InputFileCard(
                    name = sf.name,
                    sizeBytes = sf.sizeBytes,
                    durationMs = sf.durationMs,
                    format = FileUtil.extension(sf.name),
                    showTrim = feature in setOf(Feature.AUDIO_MIX, Feature.AUDIO_CONCAT, Feature.SPATIAL_AUDIO),
                    trimStartMs = sf.trimStartMs,
                    trimEndMs = sf.trimEndMs,
                    totalMs = sf.durationMs,
                    onTrimChange = { st, en -> vm.setSourceTrim(index, st, en) },
                    onRemove = { vm.removeSource(index) },
                )
            }

            // 单输入音频预览（视频暂不内嵌播放，避免占屏）
            if (!isVideoFeature && s.inputs.size == 1) {
                AudioPreviewPlayer(uri = s.inputs[0].uri)
            }

            // 参数区
            ParameterSection(feature, vm, s)

            // 预计体积
            if (s.inputs.isNotEmpty() || feature == Feature.BLANK_AUDIO) {
                EstimateCard(s.estimatedSize)
            }

            // 进度
            if (s.isProcessing) {
                LinearProgressIndicator(progress = { s.progress / 100f }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(4.dp))
                Text("处理中 ${s.progress}%", style = MaterialTheme.typography.bodySmall)
            }

            // 主按钮
            Button(
                onClick = { vm.process() },
                modifier = Modifier.fillMaxWidth(),
                enabled = !s.isProcessing,
            ) {
                Text(if (s.isProcessing) "处理中…" else "开始处理")
            }

            // 结果
            s.resultMessage?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            }

            // 视频提取音频后询问是否压缩
            if (s.postAction == PostAction.ASK_COMPRESS && s.savedUri != null) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("提取完成，是否继续压缩这段音频？", style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { vm.clearResult() }) { Text("暂不") }
                            Button(onClick = {
                                s.savedUri?.let { uri ->
                                    handoff?.set(uri, s.outputName.ifBlank { "提取音频.m4a" }, s.inputs.firstOrNull()?.durationMs ?: 0L)
                                }
                                onNavigate(Feature.AUDIO_COMPRESS.route!!)
                            }) {
                                Text("去压缩")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BgmSourceSection(vm: FeatureViewModel, s: FeatureUiState) {
    val video = s.inputs.firstOrNull { it.isVideo }
    val bgm = s.inputs.firstOrNull { !it.isVideo }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MediaImportSection(
            kind = "video",
            label = if (video == null) "① 选择视频" else "① 更换视频（当前：${video.name}）",
            onPicked = { uri, name, size, dur ->
                val idx = s.inputs.indexOfFirst { it.isVideo }
                if (idx >= 0) vm.removeSource(idx)
                vm.addSource(uri, name, size, dur, true)
            },
        )
        if (video != null) {
            MediaImportSection(
                kind = "audio",
                label = if (bgm == null) "② 选择背景音乐" else "② 更换音乐（当前：${bgm.name}）",
                onPicked = { uri, name, size, dur ->
                    val idx = s.inputs.indexOfFirst { !it.isVideo }
                    if (idx >= 0) vm.removeSource(idx)
                    vm.addSource(uri, name, size, dur, false)
                },
            )
            // 音乐裁剪
            val bgmIdx = s.inputs.indexOfFirst { !it.isVideo }
            if (bgmIdx >= 0 && bgm != null && bgm.durationMs > 0) {
                Text("背景音乐片段", style = MaterialTheme.typography.titleSmall)
                var range by remember(bgm.durationMs) {
                    mutableStateOf(bgm.trimStartMs.toFloat()..bgm.trimEndMs.toFloat().coerceAtMost(bgm.durationMs.toFloat()))
                }
                androidx.compose.material3.RangeSlider(
                    value = range,
                    onValueChange = { range = it },
                    onValueChangeFinished = { vm.setSourceTrim(bgmIdx, range.start.toLong(), range.endInclusive.toLong()) },
                    valueRange = 0f..bgm.durationMs.toFloat(),
                )
                Text("${formatDurationMs(range.start.toLong())} → ${formatDurationMs(range.endInclusive.toLong())}",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun InputFileCard(
    name: String,
    sizeBytes: Long,
    durationMs: Long,
    format: String,
    showTrim: Boolean,
    trimStartMs: Long,
    trimEndMs: Long,
    totalMs: Long,
    onTrimChange: (Long, Long) -> Unit,
    onRemove: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f))
                IconButton(onClick = onRemove) { Icon(Icons.Filled.Close, contentDescription = "移除") }
            }
            Text("${formatSize(sizeBytes)} · ${formatDuration(durationMs)} · ${format.uppercase()}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (showTrim && totalMs > 0) {
                TrimRangeSlider(totalMs, trimStartMs, trimEndMs, onTrimChange)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrimRangeSlider(
    totalMs: Long,
    startMs: Long,
    endMs: Long,
    onTrimChange: (Long, Long) -> Unit,
) {
    val total = totalMs.toFloat().coerceAtLeast(1f)
    var range = startMs.toFloat()..endMs.toFloat().coerceAtLeast(startMs.toFloat() + 1f)
    androidx.compose.material3.RangeSlider(
        value = range,
        onValueChange = { range = it },
        onValueChangeFinished = { onTrimChange(range.start.toLong(), range.endInclusive.toLong()) },
        valueRange = 0f..total,
    )
    Text("片段：${formatDurationMs(startMs)} → ${formatDurationMs(endMs)}",
        style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun EstimateCard(estimatedSize: Long) {
    Card(modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(16.dp)) {
            Text("预计输出体积：${formatSize(estimatedSize)}", style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            Text("按码率与时长估算，实际以处理结果为准", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
