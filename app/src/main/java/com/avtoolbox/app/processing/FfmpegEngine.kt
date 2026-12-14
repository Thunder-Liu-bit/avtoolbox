package com.avtoolbox.app.processing

import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.FFmpegSession
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import com.arthenica.ffmpegkit.Statistics
import java.io.File

/**
 * FFmpeg 处理内核（与 UI 无关，供所有功能复用）。
 *
 * 依赖维护中的 FFmpegKit continuation（dev.ffmpegkit-maintained），
 * 包名仍为 com.arthenica.ffmpegkit，API 与原版一致。
 */
object FfmpegEngine {

    /** 目标格式对应的音频编码器与默认码率。 */
    data class AudioEncoder(
        val codec: String,
        val defaultBitrateK: Int,
        val extension: String,
        val description: String,
        /** 内部使用的编码格式（与容器区分，例如 M4A 容器内是 AAC） */
        val codecName: String = "",
    )

    private val AUDIO_ENCODERS = mapOf(
        "mp3" to AudioEncoder(
            "libmp3lame", 192, "mp3",
            "MP3 是编码格式，几乎所有设备、播放器、剪辑软件都能打开，是分享兼容性最好的选择。",
            "MP3"
        ),
        "m4a" to AudioEncoder(
            "aac", 192, "m4a",
            "M4A 是容器格式（相当于一个盒子），盒子里装的是 AAC 编码的音频。苹果生态原生支持，文件更小，同码率下音质比 MP3 略好。",
            "AAC"
        ),
        "aac" to AudioEncoder(
            "aac", 192, "aac",
            "AAC 是裸编码文件（没有 MP4/M4A 外壳），播放器兼容性不如 M4A，适合需要直接嵌入协议流时使用。",
            "AAC"
        ),
        "wav" to AudioEncoder(
            "pcm_s16le", 0, "wav",
            "WAV 存储未压缩的 PCM 波形，体积最大且不损失任何音质，适合剪辑、混音的中间素材。",
            "PCM"
        ),
        "flac" to AudioEncoder(
            "flac", 0, "flac",
            "FLAC 是无损压缩，音质保真度与 WAV 完全相同，体积通常只有 WAV 的 50%～70%。",
            "FLAC"
        ),
        "ogg" to AudioEncoder(
            "libvorbis", 160, "ogg",
            "OGG 封装 Vorbis 编码，开源免费，同等音质下通常比 MP3 更小，但老设备兼容性一般。",
            "Vorbis"
        ),
    )

    fun encoderFor(format: String): AudioEncoder? =
        AUDIO_ENCODERS[format.lowercase()]

    /**
     * 该编码器额外需要的采样参数。
     *
     * FLAC 的坑：从有损源（MP3/AAC）解码时 FFmpeg 默认产出 float 样本，
     * FLAC 编码器会写成 24bit —— 体积比 16bit 大 50%，而对有损源毫无音质收益。
     * 这里强制 `-sample_fmt s16`（16bit）并统一采样率，让预估与实际一致。
     */
    fun sampleArgsFor(format: String): String {
        return when (format.lowercase()) {
            "flac" -> "-sample_fmt s16 -ar $PCM_SAMPLE_RATE"
            "wav" -> "-sample_fmt s16 -ar $PCM_SAMPLE_RATE"
            else -> ""
        }
    }

    fun supportedAudioFormats(): List<String> = AUDIO_ENCODERS.keys.toList()

    /**
     * 构造音频格式转换命令。
     * -y 覆盖输出，-vn 丢弃视频流，-map_metadata 保留元数据。
     */
    fun buildConvertCommand(
        inputPath: String,
        outputPath: String,
        format: String,
        bitrateK: Int? = null,
    ): String? {
        val enc = encoderFor(format) ?: return null
        val bitrate = bitrateK ?: enc.defaultBitrateK
        return buildString {
            append("-y -i \"$inputPath\" -vn -map_metadata 0 ")
            if (enc.defaultBitrateK > 0) {
                append("-c:a ${enc.codec} -b:a ${bitrate}k ")
            } else {
                append("-c:a ${enc.codec} ")
            }
            append("\"$outputPath\"")
        }
    }

    /**
     * 异步执行 FFmpeg 命令。
     * @param onProgress 进度回调 0..100（在 FFmpeg 后台线程调用）
     * @param onDone 完成回调（在 FFmpeg 后台线程调用）
     */
    fun executeAsync(
        command: String,
        totalDurationMs: Long = 0L,
        onProgress: (Int) -> Unit = {},
        onDone: (success: Boolean, message: String) -> Unit,
    ): FFmpegSession {
        return FFmpegKit.executeAsync(
            command,
            { session ->
                val ok = ReturnCode.isSuccess(session.returnCode)
                val msg = if (ok) {
                    "处理完成"
                } else {
                    session.output ?: "处理失败（返回码 ${session.returnCode}）"
                }
                onDone(ok, msg)
            },
            { /* log callback：暂不收集，出错时从 session.output 读取 */ },
            { statistics: Statistics? ->
                if (statistics != null && totalDurationMs > 0) {
                    val timeMs = statistics.time
                    if (timeMs > 0) {
                        val pct = ((timeMs.toDouble() / totalDurationMs) * 100).toInt()
                        onProgress(pct.coerceIn(0, 100))
                    }
                }
            },
        )
    }

    /**
     * 用 ffprobe 读取视频分辨率。
     *
     * 水印缩放按"相对视频宽度的比例"设定，需要知道视频实际宽高才能换算成像素。
     *
     * @return Pair(宽, 高)，探测失败返回 null
     */
    fun probeVideoDimensions(path: String): Pair<Int, Int>? {
        return try {
            val info = FFprobeKit.getMediaInformation(path).mediaInformation ?: return null
            val stream = info.streams?.firstOrNull { it.type == "video" } ?: return null
            val w = stream.width?.toInt() ?: 0
            val h = stream.height?.toInt() ?: 0
            if (w > 0 && h > 0) w to h else null
        } catch (e: Exception) {
            null
        }
    }

    /** 用 ffprobe 读取媒体时长（毫秒）。比 MediaStore 更可靠。 */
    fun probeDurationMs(path: String): Long {
        return try {
            val info = FFprobeKit.getMediaInformation(path).mediaInformation
            // getDuration() 返回 String（秒），需要解析
            val seconds = info?.duration?.toDoubleOrNull() ?: 0.0
            if (seconds > 0) (seconds * 1000).toLong() else 0L
        } catch (e: Exception) {
            0L
        }
    }

    /** 源音频的采样参数。 */
    data class AudioSpec(
        val sampleRate: Int,
        val channels: Int,
        val bitsPerSample: Int,
        /** 源文件的平均码率（bps），探测不到时为 0 */
        val bitrate: Long,
    ) {
        /** 源解码成 PCM 后的体积（字节）。 */
        fun pcmSize(durationMs: Long): Long {
            val bytesPerSample = (bitsPerSample / 8).coerceAtLeast(1)
            return (sampleRate.toLong() * channels * bytesPerSample * durationMs / 1000L)
        }
    }

    /**
     * 用 ffprobe 读取源音频的采样率 / 声道 / 位深。
     *
     * 无损格式（WAV / FLAC）转码后的体积由这些参数决定，
     * 只知道"源文件多大"是估不准的。
     */
    fun probeAudioSpec(path: String): AudioSpec? {
        return try {
            val info = FFprobeKit.getMediaInformation(path).mediaInformation ?: return null
            val stream = info.streams?.firstOrNull { it.type == "audio" } ?: return null
            val sampleRate = stream.sampleRate?.toIntOrNull() ?: return null
            if (sampleRate <= 0) return null
            val channels = stream.getNumberProperty("channels")?.toInt() ?: 2
            val bits = stream.getNumberProperty("bits_per_raw_sample")?.toInt()
                ?: stream.getNumberProperty("bits_per_sample")?.toInt()
                ?: 16
            val bitrate = stream.bitrate?.toLongOrNull() ?: 0L
            AudioSpec(sampleRate, channels.coerceAtLeast(1), bits.coerceIn(8, 32), bitrate)
        } catch (e: Exception) {
            null
        }
    }

    /** 读取ffmpeg版本，供"关于"页面与自检使用。 */
    fun version(): String = try {
        FFmpegKitConfig.getFFmpegVersion() ?: "未知"
    } catch (e: Exception) {
        "未知"
    }

    /**
     * 预估输出体积。
     *
     * 关键点：FLAC / WAV 这类无损格式的体积**取决于 PCM 原始数据率**，
     * 与源文件体积无关。若源是有损格式（MP3/AAC，128kbps），
     * 转成无损后体积会膨胀 10 倍以上，用"源大小 × 压缩比"估算必然严重偏低。
     *
     * 无损格式按「源解码后的 PCM 体积」推算：
     * - WAV：PCM 不压缩，系数 1.0
     * - FLAC：对 PCM 典型压缩比约 0.55～0.65（实测 MP3 源 0.62、WAV 源 0.595），取 0.62
     */
    fun estimateOutputSize(format: String, durationMs: Long, sourceSize: Long): Long {
        val enc = encoderFor(format) ?: return sourceSize
        val seconds = durationMs / 1000.0
        if (seconds <= 0) return 0L
        return when {
            enc.defaultBitrateK > 0 -> (enc.defaultBitrateK * 1000L / 8 * seconds).toLong()
            format == "wav" -> (PCM_SAMPLE_RATE * 2L * 2L * seconds).toLong() // 44.1kHz 16bit 立体声
            format == "flac" -> (PCM_SAMPLE_RATE * 2L * 2L * seconds * FLAC_ESTIMATE_FACTOR).toLong()
            else -> sourceSize
        }
    }

    /**
     * 更精确的无损格式体积预估：用 ffprobe 探到的源采样参数算 PCM 体积。
     *
     * 相比固定 44100/16bit 假设，这个能反映源实际的 48kHz / 24bit 等情况。
     *
     * 注意：输出侧已被 `sampleArgsFor` 统一为 44100Hz / 16bit，
     * 所以这里算的是「输出 PCM 体积」，用的始终是 44100/16bit，
     * 源的参数只用于判断声道数。
     *
     * @param format 目标格式（wav / flac）
     * @param durationMs 目标时长
     * @param sourceSpec 源音频参数，探测不到时返回 null
     */
    fun estimateLosslessSize(
        format: String,
        durationMs: Long,
        sourceSpec: AudioSpec?,
    ): Long? {
        if (sourceSpec == null) return null
        val channels = sourceSpec.channels.coerceIn(1, 2)
        val pcm = PCM_SAMPLE_RATE * channels * 2L * durationMs / 1000L
        if (pcm <= 0) return null
        return when (format.lowercase()) {
            "wav" -> pcm
            "flac" -> (pcm * FLAC_ESTIMATE_FACTOR).toLong()
            else -> null
        }
    }

    /** 无损格式估算所用的基准采样率（Hz）。 */
    const val PCM_SAMPLE_RATE = 44100L

    /**
     * FLAC 体积估算系数（相对未压缩 PCM）。
     * 实测：MP3 源 0.622、WAV 源 0.595，取 0.62。
     */
    const val FLAC_ESTIMATE_FACTOR = 0.62
}
