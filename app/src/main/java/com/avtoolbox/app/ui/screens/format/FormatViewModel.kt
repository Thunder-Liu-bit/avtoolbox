package com.avtoolbox.app.ui.screens.format

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.avtoolbox.app.AVToolboxApp
import com.avtoolbox.app.data.WorkEntity
import com.avtoolbox.app.media.MediaItem
import com.avtoolbox.app.media.OutputSaver
import com.avtoolbox.app.model.Feature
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

/**
 * 音频格式转换页面的状态与逻辑。
 * 打通「导入 → 探测 → 预估 → FFmpeg 转换 → 校验 → 保存 → 作品集」全链路。
 */
data class FormatUiState(
    val sourceUri: Uri? = null,
    val sourceName: String = "",
    val sourceSize: Long = 0L,
    val sourceDurationMs: Long = 0L,
    val sourceFormat: String = "",
    val targetFormat: String = "mp3",
    val estimatedSize: Long = 0L,
    val isConverting: Boolean = false,
    val progress: Int = 0,
    val resultMessage: String? = null,
    val savedUri: Uri? = null,
)

class FormatViewModel(app: Application) : AndroidViewModel(app) {

    private val _uiState = MutableStateFlow(FormatUiState())
    val uiState: StateFlow<FormatUiState> = _uiState.asStateFlow()

    /** 工作副本（FFmpeg 需要真实文件路径）。 */
    private var workingFile: File? = null
    private var outputFile: File? = null

    /** 从系统选择器/应用内媒体库导入后调用。 */
    fun onFileImported(uri: Uri, name: String, size: Long, durationMs: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            // 复制到工作区，拿到真实路径供 FFmpeg 与 ffprobe 使用
            val copy = FileUtil.copyToWorkspace(getApplication(), uri, "src_${System.currentTimeMillis()}")
            if (copy == null) {
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(resultMessage = "无法读取源文件") }
                }
                return@launch
            }
            workingFile = copy

            // 用 ffprobe 精确探测时长（比 MediaStore 更可靠）
            val probedDuration = FfmpegEngine.probeDurationMs(copy.absolutePath)
            val finalDuration = if (probedDuration > 0) probedDuration else durationMs
            val ext = FileUtil.extension(name)

            withContext(Dispatchers.Main) {
                _uiState.update {
                    it.copy(
                        sourceUri = uri,
                        sourceName = name,
                        sourceSize = if (size > 0) size else copy.length(),
                        sourceDurationMs = finalDuration,
                        sourceFormat = ext,
                        resultMessage = null,
                        savedUri = null,
                    )
                }
                refreshEstimate()
            }
        }
    }

    fun onFileImported(item: MediaItem) {
        onFileImported(item.uri, item.name, item.sizeBytes, item.durationMs)
    }

    fun selectTargetFormat(format: String) {
        _uiState.update { it.copy(targetFormat = format) }
        refreshEstimate()
    }

    private fun refreshEstimate() {
        val s = _uiState.value
        val estimate = FfmpegEngine.estimateOutputSize(
            s.targetFormat, s.sourceDurationMs, s.sourceSize
        )
        _uiState.update { it.copy(estimatedSize = estimate) }
    }

    /** 执行格式转换 → 校验 → 保存到 MediaStore → 写入作品集。 */
    fun convert() {
        val s = _uiState.value
        val input = workingFile
        if (input == null || !input.exists()) {
            _uiState.update { it.copy(resultMessage = "源文件不可用，请重新导入") }
            return
        }
        val out = File(input.parentFile, "out_${System.currentTimeMillis()}.${s.targetFormat}")
        outputFile = out
        val command = FfmpegEngine.buildConvertCommand(
            input.absolutePath,
            out.absolutePath,
            s.targetFormat,
        )
        if (command == null) {
            _uiState.update { it.copy(resultMessage = "不支持的目标格式") }
            return
        }

        _uiState.update { it.copy(isConverting = true, progress = 0, resultMessage = null, savedUri = null) }

        FfmpegEngine.executeAsync(
            command = command,
            totalDurationMs = s.sourceDurationMs,
            onProgress = { pct ->
                _uiState.update { it.copy(progress = pct) }
            },
            onDone = { success, message ->
                if (success) {
                    viewModelScope.launch(Dispatchers.IO) {
                        val (uri, error) = finalizeOutput(out, s)
                        withContext(Dispatchers.Main) {
                            _uiState.update {
                                it.copy(
                                    isConverting = false,
                                    progress = 100,
                                    resultMessage = if (uri != null) "转换完成，已保存到「音乐/音视频工具箱」" else error,
                                    savedUri = uri,
                                )
                            }
                        }
                    }
                } else {
                    _uiState.update {
                        it.copy(isConverting = false, resultMessage = "转换失败：$message")
                    }
                }
            },
        )
    }

    /** 校验输出 → 保存 → 写作品集，返回 (媒体Uri, 错误信息)。 */
    private suspend fun finalizeOutput(output: File, s: FormatUiState): Pair<Uri?, String> {
        if (!output.exists() || output.length() <= 0L) {
            return Pair(null, "转换失败：未生成有效输出文件")
        }

        // 按命名规则：单输入 = 源文件主名 + 功能名
        val fileName = FileUtil.singleInputName(
            s.sourceName, Feature.AUDIO_FORMAT.title, s.targetFormat
        )

        val savedUri = OutputSaver.saveAudio(getApplication(), output, fileName)
            ?: return Pair(null, "保存失败，请检查存储权限")

        // 写作品集
        val app = getApplication<AVToolboxApp>()
        val duration = FfmpegEngine.probeDurationMs(output.absolutePath)
        app.database.workDao().insert(
            WorkEntity(
                title = fileName.substringBeforeLast('.'),
                fileName = fileName,
                featureTitle = Feature.AUDIO_FORMAT.title,
                kind = "audio",
                format = s.targetFormat,
                sizeBytes = output.length(),
                durationMs = duration,
                resolution = null,
                sourceName = FileUtil.baseName(s.sourceName),
                createdAt = System.currentTimeMillis(),
                detail = "格式转换 ${s.sourceFormat.uppercase()} → ${s.targetFormat.uppercase()}",
                uri = savedUri?.toString(),
                owned = true,
            )
        )
        return Pair(savedUri, "")
    }

    fun clearResult() {
        _uiState.update { it.copy(resultMessage = null) }
    }

    fun reset() {
        workingFile?.delete()
        outputFile?.delete()
        workingFile = null
        outputFile = null
        _uiState.value = FormatUiState()
    }

    override fun onCleared() {
        super.onCleared()
        workingFile?.delete()
        outputFile?.delete()
    }
}
