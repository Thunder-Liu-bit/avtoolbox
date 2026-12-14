package com.avtoolbox.app.ui.screens.feature

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.avtoolbox.app.AVToolboxApp
import com.avtoolbox.app.data.WorkEntity
import com.avtoolbox.app.media.OutputSaver
import com.avtoolbox.app.model.Feature
import com.avtoolbox.app.processing.FfmpegCommands
import com.avtoolbox.app.processing.FfmpegEngine
import com.avtoolbox.app.util.FileUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 一个已导入的源文件（含工作副本真实路径）。 */
data class SourceFile(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val workingPath: String,
    val isVideo: Boolean,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,   // 0 表示到结尾
    /** 源音频的真实采样参数（无损格式预估体积时用） */
    val audioSpec: FfmpegEngine.AudioSpec? = null,
)

/** 视频提取音频完成后的后续动作。 */
enum class PostAction { NONE, ASK_COMPRESS }

/**
 * 通用功能处理状态。
 * 字段较多，按 feature 决定哪些字段参与 UI 与命令构造。
 */
data class FeatureUiState(
    val feature: Feature? = null,
    val inputs: List<SourceFile> = emptyList(),
    // 通用参数
    val targetFormat: String = "m4a",
    val compressLevel: Int = 2,
    val forceMp3: Boolean = false,
    val lengthModeLongest: Boolean = true,
    val loopShort: Boolean = false,
    val concatFast: Boolean = true,
    val outputName: String = "",
    val blankDurationMs: Long = 5000L,
    val resolution: String = "original",
    val videoBitrateK: Int = 2500,
    val outputAudioFormat: String = "m4a",
    val bgmVolume: Float = 0.6f,
    val originalVolume: Float = 1.0f,
    val loopBgm: Boolean = false,
    val watermarkType: String = "text",
    val watermarkText: String = "",
    val watermarkColor: String = "#FFFFFF",
    /** 字号占视频高度的比例（0.01~0.2），默认 5% */
    val watermarkFontPercent: Float = 0.05f,
    val watermarkAlpha: Float = 1.0f,
    val watermarkImageUri: Uri? = null,
    val watermarkImageName: String = "",
    /** 水印水平位置比例 0..1（0=贴左，1=贴右），由预览画布拖拽设置 */
    val watermarkXPercent: Float = 0.5f,
    /** 水印垂直位置比例 0..1（0=贴顶，1=贴底） */
    val watermarkYPercent: Float = 0.5f,
    /** 图片水印宽度占视频宽度的比例 0..1 */
    val watermarkWidthPercent: Float = 0.25f,
    /** 视频分辨率（水印坐标换算用），探测不到时为 null */
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    // 处理状态
    val estimatedSize: Long = 0L,
    val isProcessing: Boolean = false,
    val progress: Int = 0,
    val resultMessage: String? = null,
    val savedUri: Uri? = null,
    val postAction: PostAction = PostAction.NONE,
)

/**
 * 12 个功能的通用 ViewModel。
 * 差异（命令构造 / 命名 / 是否校验体积）由 feature 分支决定。
 */
class FeatureViewModel(app: Application) : AndroidViewModel(app) {

    private val _uiState = MutableStateFlow(FeatureUiState())
    val uiState: StateFlow<FeatureUiState> = _uiState.asStateFlow()

    private var outputFile: File? = null

    fun initFeature(feature: Feature) {
        val defaults = when (feature) {
            Feature.BLANK_AUDIO -> _uiState.value.copy(targetFormat = "wav", blankDurationMs = 5000L)
            Feature.AUDIO_COMPRESS -> _uiState.value.copy(targetFormat = "mp3")
            Feature.VIDEO_EXTRACT_AUDIO -> _uiState.value.copy(targetFormat = "m4a")
            Feature.AUDIO_MIX, Feature.AUDIO_CONCAT, Feature.SPATIAL_AUDIO -> _uiState.value.copy(targetFormat = "m4a")
            else -> _uiState.value
        }
        _uiState.value = defaults.copy(
            feature = feature,
            resultMessage = null,
            savedUri = null,
            postAction = PostAction.NONE,
        )
    }

    /** 导入一个文件（自动复制到工作区并探测时长）。 */
    fun addSource(uri: Uri, name: String, size: Long, hintDurationMs: Long, isVideo: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val copy = FileUtil.copyToWorkspace(
                getApplication(), uri, "src_${System.currentTimeMillis()}_${Math.random().toLong()}"
            )
            if (copy == null) {
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(resultMessage = "无法读取源文件") }
                }
                return@launch
            }
            val probed = FfmpegEngine.probeDurationMs(copy.absolutePath)
            val duration = if (probed > 0) probed else hintDurationMs
            // 探测源音频的真实采样参数（无损格式预估体积要用）
            val audioSpec = if (!isVideo) {
                FfmpegEngine.probeAudioSpec(copy.absolutePath)
            } else null
            // 视频分辨率（水印坐标换算用）
            val dims = if (isVideo) FfmpegEngine.probeVideoDimensions(copy.absolutePath) else null
            val sf = SourceFile(
                uri = uri,
                name = name,
                sizeBytes = if (size > 0) size else copy.length(),
                durationMs = duration,
                workingPath = copy.absolutePath,
                isVideo = isVideo,
                trimStartMs = 0L,
                trimEndMs = duration,
                audioSpec = audioSpec,
            )
            // 编号查询需要访问数据库（Room 禁止主线程查询），在 IO 线程先算好
            val pendingName = if (_uiState.value.outputName.isBlank() && _uiState.value.inputs.size >= 1) {
                nextMultiName(
                    _uiState.value.feature,
                    inheritExt(_uiState.value, _uiState.value.inputs + sf, _uiState.value.feature),
                )
            } else null
            withContext(Dispatchers.Main) {
                _uiState.update {
                    val inputs = it.inputs + sf
                    it.copy(
                        inputs = inputs,
                        resultMessage = null,
                        savedUri = null,
                        postAction = PostAction.NONE,
                        outputName = if (it.outputName.isBlank() && inputs.size > 1) {
                            pendingName ?: it.outputName
                        } else it.outputName,
                        trimEndMs = if (it.feature == Feature.VIDEO_TRIM && it.trimEndMs <= 0L) duration else it.trimEndMs,
                        estimatedSize = estimate(it.copy(inputs = inputs)),
                        videoWidth = dims?.first ?: it.videoWidth,
                        videoHeight = dims?.second ?: it.videoHeight,
                    )
                }
            }
        }
    }

    fun removeSource(index: Int) {
        _uiState.update {
            val inputs = it.inputs.toMutableList()
            if (index in inputs.indices) inputs.removeAt(index)
            it.copy(inputs = inputs, estimatedSize = estimate(it.copy(inputs = inputs)))
        }
    }

    /** 单输入功能重新选择时先清空旧输入。 */
    fun clearSources() {
        _uiState.update {
            it.copy(
                inputs = emptyList(), outputName = "", trimStartMs = 0L, trimEndMs = 0L,
                resultMessage = null, savedUri = null, postAction = PostAction.NONE,
            )
        }
    }

    // ---- 参数 setter ----
    /**
     * 切换目标输出格式。
     *
     * 除了更新格式本身，还要同步修正输出文件名后缀 ——
     * 否则会出现"内容是 FLAC、文件名却是 .m4a"的错位。
     */
    fun setTargetFormat(v: String) {
        _uiState.update {
            val base = it.copy(targetFormat = v)
            base.copy(
                outputName = syncOutputExtension(base),
                estimatedSize = estimate(base),
            )
        }
    }

    /** 把输出文件名的后缀同步为当前生效的输出扩展名。 */
    private fun syncOutputExtension(s: FeatureUiState): String {
        val name = s.outputName
        if (name.isBlank()) return name
        val ext = inheritExt(s, s.inputs, s.feature)
        // 单输入功能的文件名来自源文件名，其扩展名由 inheritExt 决定；
        // 多输入功能用户可自由命名，这里只在后缀明显是音频/视频扩展名时才替换。
        return FileUtil.replaceExtension(name, ext)
    }
    fun setCompressLevel(v: Int) { _uiState.update { it.copy(compressLevel = v, estimatedSize = estimate(it.copy(compressLevel = v))) } }
    fun setForceMp3(v: Boolean) { _uiState.update { it.copy(forceMp3 = v, estimatedSize = estimate(it.copy(forceMp3 = v))) } }
    fun setLengthModeLongest(v: Boolean) { _uiState.update { it.copy(lengthModeLongest = v) } }
    fun setLoopShort(v: Boolean) { _uiState.update { it.copy(loopShort = v) } }
    fun setConcatFast(v: Boolean) { _uiState.update { it.copy(concatFast = v) } }
    fun setOutputName(v: String) { _uiState.update { it.copy(outputName = v) } }
    fun setBlankDurationMs(v: Long) { _uiState.update { it.copy(blankDurationMs = v, estimatedSize = estimate(it.copy(blankDurationMs = v))) } }
    fun setResolution(v: String) { _uiState.update { it.copy(resolution = v) } }
    fun setVideoBitrateK(v: Int) { _uiState.update { it.copy(videoBitrateK = v, estimatedSize = estimate(it.copy(videoBitrateK = v))) } }
    fun setOutputAudioFormat(v: String) { _uiState.update { it.copy(outputAudioFormat = v, estimatedSize = estimate(it.copy(outputAudioFormat = v))) } }
    fun setBgmVolume(v: Float) { _uiState.update { it.copy(bgmVolume = v) } }
    fun setOriginalVolume(v: Float) { _uiState.update { it.copy(originalVolume = v) } }
    fun setLoopBgm(v: Boolean) { _uiState.update { it.copy(loopBgm = v) } }
    fun setWatermarkType(v: String) { _uiState.update { it.copy(watermarkType = v) } }
    fun setWatermarkText(v: String) { _uiState.update { it.copy(watermarkText = v) } }
    fun setWatermarkColor(v: String) { _uiState.update { it.copy(watermarkColor = v) } }
    fun setWatermarkFontPercent(v: Float) { _uiState.update { it.copy(watermarkFontPercent = v.coerceIn(0.01f, 0.3f)) } }
    fun setWatermarkAlpha(v: Float) { _uiState.update { it.copy(watermarkAlpha = v) } }
    fun setWatermarkImage(uri: Uri, name: String) { _uiState.update { it.copy(watermarkImageUri = uri, watermarkImageName = name) } }
    /** 设置水印位置（归一化比例 0..1），由预览画布拖拽产生。 */
    fun setWatermarkPosition(xPercent: Float, yPercent: Float) {
        _uiState.update {
            it.copy(
                watermarkXPercent = xPercent.coerceIn(0f, 1f),
                watermarkYPercent = yPercent.coerceIn(0f, 1f),
            )
        }
    }
    /** 设置图片水印宽度占视频宽度的比例 0..1。 */
    fun setWatermarkWidthPercent(v: Float) {
        _uiState.update { it.copy(watermarkWidthPercent = v.coerceIn(0.02f, 1f)) }
    }
    /**
     * 更新视频裁剪范围。
     *
     * 必须重算预估体积 —— 裁剪时长直接决定输出大小（裁剪/水印都按码率×时长算）。
     */
    fun setTrimRange(startMs: Long, endMs: Long) {
        _uiState.update {
            it.copy(
                trimStartMs = startMs,
                trimEndMs = endMs,
                estimatedSize = estimate(it.copy(trimStartMs = startMs, trimEndMs = endMs)),
            )
        }
    }

    /** 更新某个输入文件的裁剪范围。 */
    fun setSourceTrim(index: Int, startMs: Long, endMs: Long) {
        _uiState.update {
            val inputs = it.inputs.toMutableList()
            if (index in inputs.indices) inputs[index] = inputs[index].copy(trimStartMs = startMs, trimEndMs = endMs)
            it.copy(inputs = inputs, estimatedSize = estimate(it.copy(inputs = inputs)))
        }
    }

    fun clearResult() { _uiState.update { it.copy(resultMessage = null, postAction = PostAction.NONE) } }

    /** 供"视频提取音频 → 压缩"复用：把已保存结果作为新输入导入。 */
    fun addSavedAsInput() {
        val s = _uiState.value
        val uri = s.savedUri ?: return
        val name = s.outputName.ifBlank { "提取音频" }
        addSource(uri, name, 0L, s.inputs.firstOrNull()?.durationMs ?: 0L, false)
    }

    // ---- 继承/命名辅助 ----

    private fun inheritableAudioExt(ext: String): String =
        if (FfmpegEngine.encoderFor(ext) != null) ext else "m4a"

    /**
     * 推断实际生效的输出扩展名。
     *
     * 必须基于传入的状态快照计算，不能读 `_uiState.value` ——
     * 在 `update {}` 块内 `_uiState.value` 仍是旧值，
     * 会导致"刚切到 FLAC 却仍按 m4a 命名 / 预估"这类错位。
     */
    private fun inheritExt(s: FeatureUiState, inputs: List<SourceFile>, feature: Feature?): String {
        val ext = FileUtil.extension(inputs.firstOrNull()?.name ?: "")
        return when (feature) {
            Feature.AUDIO_COMPRESS -> if (s.forceMp3) "mp3" else inheritableAudioExt(ext)
            // 快速拼接是 -c copy 直接复制码流，输出容器必须与源一致；兼容模式才可按目标格式重编码
            Feature.AUDIO_CONCAT -> if (s.concatFast && ext.isNotBlank()) {
                inheritableAudioExt(ext)
            } else {
                s.targetFormat
            }
            Feature.AUDIO_MIX, Feature.SPATIAL_AUDIO -> s.targetFormat
            Feature.BLANK_AUDIO -> s.targetFormat
            Feature.VIDEO_EXTRACT_AUDIO -> s.outputAudioFormat
            else -> if (ext.isNotBlank()) ext else "m4a" // 视频类 / 伴奏 / 倒放：继承原格式
        }
    }

    /**
     * 多输入缺省名称：功能名 + 自增编号。
     *
     * 编号取「该功能已有的作品数量 + 1」，这样连续做同一功能时
     * 会得到 001 / 002 / 003，而不是每次都撞名后变成 "001 (1)"。
     * 注意：必须在后台线程调用（Room 禁止主线程查询）。
     */
    private fun nextMultiName(feature: Feature?, ext: String): String {
        val title = feature?.title ?: "输出"
        val existing = runCatching {
            AVToolboxApp.instance.database.workDao().countByFeatureTitleBlocking(title)
        }.getOrDefault(0)
        return FileUtil.multiInputDefaultName(title, existing, ext, startIndex = 1)
    }

    /** 预计体积。 */
    private fun estimate(s: FeatureUiState): Long {
        val f = s.feature ?: return 0L
        val inputs = s.inputs
        val totalMs = when (f) {
            Feature.BLANK_AUDIO -> s.blankDurationMs
            Feature.VIDEO_CHANGE_BGM -> inputs.firstOrNull { it.isVideo }?.durationMs ?: 0L
            // 裁剪：必须用裁剪后的时长，不能用源时长
            Feature.VIDEO_TRIM -> trimDurationMs(s)
            else -> if (s.lengthModeLongest) {
                inputs.maxOfOrNull { it.durationMs } ?: 0L
            } else {
                inputs.minOfOrNull { it.durationMs } ?: 0L
            }
        }
        return when (f) {
            Feature.AUDIO_COMPRESS -> {
                val srcExt = FileUtil.extension(inputs.firstOrNull()?.name ?: "")
                FfmpegCommands.estimateCompressedSize(
                    sourceSize = inputs.sumOf { it.sizeBytes },
                    durationMs = totalMs,
                    level = s.compressLevel,
                    forceMp3 = s.forceMp3,
                    sourceExt = srcExt,
                )
            }
            Feature.AUDIO_MIX, Feature.AUDIO_CONCAT, Feature.SPATIAL_AUDIO ->
                FfmpegEngine.estimateOutputSize(
                    inheritExt(s, inputs, f), totalMs, inputs.sumOf { it.sizeBytes }
                )
                .let { fallback ->
                    // 无损格式用源的真实采样参数算，更准
                    val ext = inheritExt(s, inputs, f)
                    val spec = inputs.firstOrNull { it.audioSpec != null }?.audioSpec
                    FfmpegEngine.estimateLosslessSize(ext, totalMs, spec) ?: fallback
                }
            Feature.AUDIO_REVERSE, Feature.ACCOMPANIMENT ->
                // 继承原格式重编码：体积 = 目标码率 × 时长（与源大小基本一致，但是算出来的）
                FfmpegEngine.estimateOutputSize(
                    inheritExt(s, inputs, f), totalMs, inputs.sumOf { it.sizeBytes }
                )
            Feature.BLANK_AUDIO -> FfmpegEngine.estimateOutputSize(s.targetFormat, totalMs, 0L)
            Feature.VIDEO_EXTRACT_AUDIO -> FfmpegEngine.estimateOutputSize(s.outputAudioFormat, totalMs, 0L)
            Feature.VIDEO_COMPRESS -> (s.videoBitrateK.toLong() * 1000L / 8 * totalMs / 1000L)
            // 裁剪：流复制不重编码，体积按裁剪时长比例缩小（画质无损）
            Feature.VIDEO_TRIM -> {
                val src = inputs.firstOrNull()
                FfmpegCommands.estimateVideoTrimCopySize(
                    sourceSize = src?.sizeBytes ?: 0L,
                    sourceDurationMs = src?.durationMs ?: 0L,
                    trimDurationMs = totalMs,
                )
            }
            // 水印：叠加图层必须重编码，固定 2500k + 128k
            Feature.VIDEO_WATERMARK ->
                FfmpegCommands.estimateVideoReencodeSize(totalMs)
            // 改 BGM：视频流 -c:v copy 体积不变，只替换音轨，故约等于源视频大小
            Feature.VIDEO_CHANGE_BGM ->
                inputs.firstOrNull { it.isVideo }?.sizeBytes ?: inputs.sumOf { it.sizeBytes }
            else -> inputs.sumOf { it.sizeBytes }
        }
    }

    /**
     * 视频裁剪的输出时长（毫秒）。
     *
     * 取 trimStartMs / trimEndMs；未设置 end 时用源时长。
     */
    private fun trimDurationMs(s: FeatureUiState): Long {
        val srcDuration = s.inputs.firstOrNull()?.durationMs ?: 0L
        val start = s.trimStartMs.coerceAtLeast(0L)
        val end = if (s.trimEndMs > start) s.trimEndMs else srcDuration
        return (end - start).coerceAtLeast(0L)
    }

    /** 是否"未变小不保存"（压缩类功能）。 */
    private val Feature.keepOnlyIfSmaller: Boolean
        get() = this == Feature.AUDIO_COMPRESS || this == Feature.VIDEO_COMPRESS

    // ---- 主处理流程 ----

    fun process() {
        val s = _uiState.value
        val f = s.feature ?: return
        if (!canProcess(s)) {
            _uiState.update { it.copy(resultMessage = "请先导入所需文件") }
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            val outDir = FileUtil.workspaceDir(getApplication())
            if (!outDir.exists()) outDir.mkdirs()
            val ext = inheritExt(s, s.inputs, f)
            val outputName = resolveOutputName(s, f, ext)
            val out = File(outDir, "out_${System.currentTimeMillis()}.$ext")
            outputFile = out

            val command = try {
                buildCommand(s, f, out.absolutePath, ext)
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(resultMessage = "命令构造失败：${e.message}") }
                }
                return@launch
            }
            if (command.isNullOrBlank()) {
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(resultMessage = "不支持的参数组合") }
                }
                return@launch
            }

            withContext(Dispatchers.Main) {
                _uiState.update { it.copy(isProcessing = true, progress = 0, resultMessage = null, savedUri = null, postAction = PostAction.NONE) }
            }

            val totalMs = estimateTotalDuration(s, f)
            // 快速拼接失败时自动降级到兼容模式（不同编码的音频无法直接 copy）
            val canFallback = f == Feature.AUDIO_CONCAT && s.concatFast
            var retried = false

            FfmpegEngine.executeAsync(
                command = command,
                totalDurationMs = totalMs,
                onProgress = { pct -> _uiState.update { it.copy(progress = pct) } },
                onDone = { success, message ->
                    if (success) {
                        viewModelScope.launch(Dispatchers.IO) {
                            val result = finalize(s, f, out, outputName)
                            withContext(Dispatchers.Main) {
                                _uiState.update {
                                    it.copy(
                                        isProcessing = false,
                                        progress = 100,
                                        resultMessage = result.message,
                                        savedUri = result.uri,
                                        postAction = result.postAction,
                                    )
                                }
                            }
                        }
                    } else if (canFallback && !retried) {
                        // 降级重试：用兼容模式重新执行
                        retried = true
                        viewModelScope.launch(Dispatchers.IO) {
                            val fallback = try {
                                buildCommand(s.copy(concatFast = false), f, out.absolutePath, ext)
                            } catch (e: Exception) {
                                null
                            }
                            if (fallback.isNullOrBlank()) {
                                withContext(Dispatchers.Main) {
                                    _uiState.update {
                                        it.copy(isProcessing = false, resultMessage = "处理失败：$message")
                                    }
                                }
                                return@launch
                            }
                            withContext(Dispatchers.Main) {
                                _uiState.update { it.copy(progress = 0, resultMessage = "快速模式不可用，已切换兼容模式重试…") }
                            }
                            FfmpegEngine.executeAsync(
                                command = fallback,
                                totalDurationMs = totalMs,
                                onProgress = { pct -> _uiState.update { it.copy(progress = pct) } },
                                onDone = { ok2, msg2 ->
                                    if (ok2) {
                                        viewModelScope.launch(Dispatchers.IO) {
                                            val result = finalize(s, f, out, outputName)
                                            withContext(Dispatchers.Main) {
                                                _uiState.update {
                                                    it.copy(
                                                        isProcessing = false,
                                                        progress = 100,
                                                        resultMessage = result.message,
                                                        savedUri = result.uri,
                                                        postAction = result.postAction,
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        _uiState.update {
                                            it.copy(isProcessing = false, resultMessage = "处理失败：$msg2")
                                        }
                                    }
                                },
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(isProcessing = false, resultMessage = "处理失败：$message")
                        }
                    }
                },
            )
        }
    }

    private fun canProcess(s: FeatureUiState): Boolean {
        val f = s.feature ?: return false
        return when (f) {
            Feature.BLANK_AUDIO -> s.blankDurationMs > 0
            Feature.AUDIO_MIX, Feature.AUDIO_CONCAT -> s.inputs.size >= 2 && s.inputs.all { !it.isVideo }
            Feature.SPATIAL_AUDIO -> s.inputs.size == 2 && s.inputs.all { !it.isVideo }
            Feature.VIDEO_CHANGE_BGM -> s.inputs.any { it.isVideo } && s.inputs.any { !it.isVideo }
            else -> s.inputs.isNotEmpty()
        }
    }

    private fun estimateTotalDuration(s: FeatureUiState, f: Feature): Long = when (f) {
        Feature.BLANK_AUDIO -> s.blankDurationMs
        Feature.VIDEO_CHANGE_BGM -> s.inputs.firstOrNull { it.isVideo }?.durationMs ?: 0L
        else -> if (s.lengthModeLongest) {
            s.inputs.maxOfOrNull { it.durationMs } ?: 0L
        } else {
            s.inputs.minOfOrNull { it.durationMs } ?: 0L
        }
    }

    private fun resolveOutputName(s: FeatureUiState, f: Feature, ext: String): String {
        if (s.inputs.size == 1) {
            return FileUtil.singleInputName(s.inputs[0].name, f.title, ext)
        }
        if (s.outputName.isNotBlank()) {
            val withExt = if (s.outputName.contains('.')) s.outputName else "${s.outputName}.$ext"
            return withExt
        }
        return nextMultiName(f, ext)
    }

    /** 各功能构造命令。 */
    private suspend fun buildCommand(s: FeatureUiState, f: Feature, out: String, ext: String): String? {
        val paths = s.inputs.map { it.workingPath }
        val durs = s.inputs.map { it.durationMs }
        val trims = s.inputs.map { it.trimStartMs to it.trimEndMs }
        return when (f) {
            Feature.AUDIO_COMPRESS -> FfmpegCommands.audioCompress(
                paths[0], out, s.compressLevel, s.forceMp3, FileUtil.extension(s.inputs[0].name)
            )
            Feature.AUDIO_MIX -> FfmpegCommands.audioMix(
                paths, durs, out, s.lengthModeLongest, s.loopShort, ext, trims
            )
            Feature.ACCOMPANIMENT -> FfmpegCommands.accompaniment(paths[0], out, ext)
            Feature.AUDIO_CONCAT -> {
                // 按索引判断是否有片段被真正裁剪（trimEnd 默认等于完整时长）
                val hasTrim = trims.indices.any { i ->
                    val (st, en) = trims[i]
                    val full = durs.getOrElse(i) { 0L }
                    st > 0L || (en > 0L && en < full)
                }
                if (s.concatFast && !hasTrim) {
                    val listFile = File(outDir(), "concat_${System.currentTimeMillis()}.txt")
                    withContext(Dispatchers.IO) {
                        listFile.writeText(FfmpegCommands.concatListContent(paths))
                    }
                    FfmpegCommands.audioConcatFast(listFile.absolutePath, out)
                } else {
                    FfmpegCommands.audioConcatCompatible(paths, out, ext, trims)
                }
            }
            Feature.AUDIO_REVERSE -> FfmpegCommands.audioReverse(paths[0], out, ext)
            Feature.SPATIAL_AUDIO -> FfmpegCommands.spatialAudio(
                paths, durs, out, s.lengthModeLongest, ext
            )
            Feature.BLANK_AUDIO -> FfmpegCommands.blankAudio(out, s.blankDurationMs, s.targetFormat)
            Feature.VIDEO_COMPRESS -> FfmpegCommands.videoCompress(
                paths[0], out, s.resolution, s.videoBitrateK, FileUtil.extension(s.inputs[0].name)
            )
            Feature.VIDEO_EXTRACT_AUDIO -> FfmpegCommands.videoExtractAudio(paths[0], out, s.outputAudioFormat)
            Feature.VIDEO_CHANGE_BGM -> {
                val video = s.inputs.first { it.isVideo }
                val bgm = s.inputs.first { !it.isVideo }
                FfmpegCommands.videoChangeBgm(
                    video.workingPath, bgm.workingPath, video.durationMs, bgm.durationMs,
                    out, s.loopBgm, s.originalVolume, s.bgmVolume,
                    FileUtil.extension(video.name)
                )
            }
            Feature.VIDEO_TRIM -> {
                val start = s.trimStartMs.coerceAtLeast(0L)
                val end = if (s.trimEndMs > start) s.trimEndMs else s.inputs[0].durationMs
                FfmpegCommands.videoTrim(paths[0], out, start, end, FileUtil.extension(s.inputs[0].name))
            }
            Feature.VIDEO_WATERMARK -> {
                val logoPath = if (s.watermarkType == "image" && s.watermarkImageUri != null) {
                    val f2 = FileUtil.copyToWorkspace(
                        getApplication(), s.watermarkImageUri!!, "logo_${System.currentTimeMillis()}"
                    )
                    f2?.absolutePath
                } else null
                val wm = FfmpegCommands.WatermarkSpec(
                    type = s.watermarkType,
                    text = s.watermarkText,
                    color = s.watermarkColor,
                    fontHeightPercent = s.watermarkFontPercent,
                    alpha = s.watermarkAlpha,
                    imagePath = logoPath,
                    xPercent = s.watermarkXPercent,
                    yPercent = s.watermarkYPercent,
                    widthPercent = s.watermarkWidthPercent,
                    videoWidth = if (s.videoWidth > 0) s.videoWidth else 1080,
                    videoHeight = if (s.videoHeight > 0) s.videoHeight else 1920,
                )
                FfmpegCommands.videoWatermark(paths[0], out, wm, FileUtil.extension(s.inputs[0].name))
            }
            else -> null
        }
    }

    private fun outDir(): File = FileUtil.workspaceDir(getApplication())

    data class FinalizeResult(val uri: Uri?, val message: String, val postAction: PostAction = PostAction.NONE)

    private suspend fun finalize(
        s: FeatureUiState,
        f: Feature,
        out: File,
        outputName: String,
    ): FinalizeResult {
        if (!out.exists() || out.length() <= 0L) {
            return FinalizeResult(null, "处理失败：未生成有效输出文件")
        }

        // 压缩类：未变小则不保存
        if (f.keepOnlyIfSmaller) {
            val sourceSize = s.inputs.sumOf { it.sizeBytes }
            if (sourceSize > 0 && out.length() >= sourceSize) {
                out.delete()
                return FinalizeResult(null, "输出体积未减小（${formatSizeSafe(out.length())}），按规则未保存")
            }
        }

        val isVideoOut = f in setOf(
            Feature.VIDEO_COMPRESS, Feature.VIDEO_CHANGE_BGM,
            Feature.VIDEO_TRIM, Feature.VIDEO_WATERMARK
        )
        val savedUri = if (isVideoOut) {
            OutputSaver.saveVideo(getApplication(), out, outputName)
        } else {
            OutputSaver.saveAudio(getApplication(), out, outputName)
        } ?: return FinalizeResult(null, "保存失败，请检查存储权限")

        val app = getApplication<AVToolboxApp>()
        val duration = FfmpegEngine.probeDurationMs(out.absolutePath)
        app.database.workDao().insert(
            WorkEntity(
                title = outputName.substringBeforeLast('.'),
                fileName = outputName,
                featureTitle = f.title,
                kind = if (isVideoOut) "video" else "audio",
                format = FileUtil.extension(outputName),
                sizeBytes = out.length(),
                durationMs = duration,
                resolution = null,
                sourceName = if (s.inputs.size == 1) FileUtil.baseName(s.inputs[0].name) else "",
                createdAt = System.currentTimeMillis(),
                detail = buildDetail(s, f),
                uri = savedUri?.toString(),
                owned = true,
            )
        )

        val dirLabel = if (isVideoOut) "视频/音视频工具箱" else "音乐/音视频工具箱"
        val post = if (f == Feature.VIDEO_EXTRACT_AUDIO) PostAction.ASK_COMPRESS else PostAction.NONE
        return FinalizeResult(savedUri, "处理完成，已保存到「$dirLabel」", post)
    }

    private fun buildDetail(s: FeatureUiState, f: Feature): String = when (f) {
        Feature.AUDIO_COMPRESS -> "压缩等级 ${s.compressLevel + 1}/5${if (s.forceMp3) " · 输出MP3" else " · 继承原格式"}"
        Feature.AUDIO_MIX -> "音频混音 · ${if (s.lengthModeLongest) "最长" else "最短"}${if (s.loopShort && s.lengthModeLongest) " · 循环" else ""}"
        Feature.AUDIO_CONCAT -> "音频拼接 · ${if (s.concatFast) "快速" else "兼容"}模式"
        Feature.SPATIAL_AUDIO -> "空间音频 · ${if (s.lengthModeLongest) "最长" else "最短"}"
        Feature.BLANK_AUDIO -> "空白音频 ${s.blankDurationMs}ms"
        Feature.VIDEO_COMPRESS -> "视频压缩 · ${s.resolution} · ${s.videoBitrateK}kbps"
        Feature.VIDEO_EXTRACT_AUDIO -> "提取音频 → ${s.outputAudioFormat.uppercase()}"
        Feature.VIDEO_CHANGE_BGM -> "改背景音乐 · 音量${(s.bgmVolume * 100).toInt()}%"
        Feature.VIDEO_TRIM -> "视频裁剪"
        Feature.VIDEO_WATERMARK -> "水印 · ${if (s.watermarkType == "text") "文字" else "图片"}"
        else -> f.title
    }

    private fun formatSizeSafe(bytes: Long): String = com.avtoolbox.app.util.formatSize(bytes)

    override fun onCleared() {
        super.onCleared()
        outputFile?.delete()
    }
}
