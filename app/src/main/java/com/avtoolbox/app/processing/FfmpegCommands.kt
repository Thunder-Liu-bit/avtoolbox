package com.avtoolbox.app.processing

import java.io.File
import java.util.Locale

/**
 * 各功能的 FFmpeg 命令构造（纯逻辑，与 UI 无关）。
 *
 * 命令字符串交给 FFmpegKit.executeAsync，内部按空格分词并识别引号，
 * 因此所有路径都用双引号包裹；filter_complex 表达式整体用双引号包裹。
 */
object FfmpegCommands {

    private val LOSSY_FORMATS = setOf("mp3", "m4a", "aac", "ogg", "opus")
    private val COMPRESS_BITRATES = listOf(192, 128, 96, 64, 48)
    private val WAV_SAMPLE_RATES = listOf(44100, 22050, 16000, 11025, 8000)

    /** 视频重编码（裁剪 / 水印）使用的固定视频码率。 */
    const val VIDEO_ENCODE_BITRATE_K = 2500

    /** 视频功能默认音频码率。 */
    const val VIDEO_AUDIO_BITRATE_K = 128

    /**
     * 视频重编码（裁剪 / 水印）的输出体积预估。
     *
     * 这两个功能都固定用 `-b:v 2500k -b:a 128k` 重编码，
     * 所以体积只取决于输出时长，与源文件大小无关。
     *
     * @param durationMs 输出时长（裁剪功能传裁剪后的时长，不是源时长）
     */
    fun estimateVideoReencodeSize(durationMs: Long): Long {
        if (durationMs <= 0) return 0L
        val totalKbps = VIDEO_ENCODE_BITRATE_K + VIDEO_AUDIO_BITRATE_K
        return totalKbps.toLong() * 1000L / 8 * durationMs / 1000L
    }

    private fun fmt(value: Double): String = String.format(Locale.US, "%.3f", value)

    // --------------------------------------------------------------------
    // 音频压缩
    // --------------------------------------------------------------------

    /**
     * @param level 压缩等级 0..4，越高体积越小
     * @param forceMp3 是否强制输出 MP3（关闭则继承原格式）
     */
    fun audioCompress(
        input: String,
        output: String,
        level: Int,
        forceMp3: Boolean,
        sourceExt: String,
    ): String {
        val lv = level.coerceIn(0, 4)
        val ext = if (forceMp3) "mp3" else sourceExt.lowercase()

        // 无损格式：降采样率 / 提高 FLAC 压缩等级
        if (ext == "wav") {
            val sr = WAV_SAMPLE_RATES[lv]
            return "-y -i \"$input\" -vn -c:a pcm_s16le -ar $sr \"$output\""
        }
        if (ext == "flac") {
            val cl = lv * 2 // 0..8，越高压缩越强（音质无损）
            // 强制 16bit：FFmpeg 从有损源解码时默认产出 float，
            // FLAC 编码器会写成 24bit，体积凭空大 50% 且对有损源无收益。
            return "-y -i \"$input\" -vn -c:a flac -compression_level $cl -sample_fmt s16 -ar 44100 \"$output\""
        }

        val enc = FfmpegEngine.encoderFor(ext) ?: FfmpegEngine.encoderFor("mp3")!!
        val bitrate = if (enc.defaultBitrateK > 0) {
            COMPRESS_BITRATES[lv].coerceAtMost(enc.defaultBitrateK)
        } else {
            COMPRESS_BITRATES[lv]
        }
        return "-y -i \"$input\" -vn -map_metadata 0 -c:a ${enc.codec} -b:a ${bitrate}k \"$output\""
    }

    /** 预估压缩码率，供 UI 展示预计体积。 */
    fun compressBitrateK(level: Int, sourceExt: String, forceMp3: Boolean): Int {
        val lv = level.coerceIn(0, 4)
        val ext = if (forceMp3) "mp3" else sourceExt.lowercase()
        val enc = FfmpegEngine.encoderFor(ext)
        val base = COMPRESS_BITRATES[lv]
        return if (enc != null && enc.defaultBitrateK > 0) base.coerceAtMost(enc.defaultBitrateK) else base
    }

    /**
     * 按压缩等级估算输出体积（与 audioCompress 的实际参数保持一致）。
     * - 有损格式：等级对应码率 × 时长
     * - WAV：等级对应采样率 × 16bit × 双声道 × 时长
     * - FLAC：按 16bit PCM 原始数据率估算。
     *   注意不能用「源大小 × 压缩比」——源若是有损 MP3/AAC，
     *   解码成 PCM 后体积必然膨胀十几倍，公式会严重低估。
     */
    fun estimateCompressedSize(
        sourceSize: Long,
        durationMs: Long,
        level: Int,
        forceMp3: Boolean,
        sourceExt: String,
    ): Long {
        val lv = level.coerceIn(0, 4)
        val ext = if (forceMp3) "mp3" else sourceExt.lowercase()
        val seconds = durationMs / 1000.0
        if (seconds <= 0) return 0L
        return when (ext) {
            "wav" -> (WAV_SAMPLE_RATES[lv] * 2L * 2L * seconds).toLong()
            "flac" -> (FfmpegEngine.PCM_SAMPLE_RATE * 2L * 2L * seconds * FfmpegEngine.FLAC_ESTIMATE_FACTOR).toLong()
            else -> {
                val bitrate = compressBitrateK(lv, sourceExt, forceMp3)
                (bitrate.toLong() * 1000L / 8 * seconds).toLong()
            }
        }
    }

    // --------------------------------------------------------------------
    // 音频混音（amix）
    // --------------------------------------------------------------------

    fun audioMix(
        inputs: List<String>,
        durationsMs: List<Long>,
        output: String,
        modeLongest: Boolean,
        loopShort: Boolean,
        format: String,
        trims: List<Pair<Long, Long>> = emptyList(),  // (startMs, endMs)
    ): String {
        val enc = FfmpegEngine.encoderFor(format) ?: FfmpegEngine.encoderFor("m4a")!!
        // 每个片段的有效时长（考虑裁剪）
        val clipDurations = inputs.indices.map { i ->
            val d = durationsMs.getOrElse(i) { 0L }
            val (st, en) = trims.getOrElse(i) { 0L to 0L }
            (if (en > st) en - st else d).coerceAtLeast(0L)
        }
        val targetMs = if (modeLongest) {
            (clipDurations.maxOrNull() ?: 0L).coerceAtLeast(1L)
        } else {
            (clipDurations.minOrNull() ?: 0L).coerceAtLeast(1L)
        }
        val inPart = inputs.joinToString(" ") { "-i \"$it\"" }

        val filters = inputs.indices.map { i ->
            val d = clipDurations.getOrElse(i) { 0L }
            val (st, en) = trims.getOrElse(i) { 0L to 0L }
            val chain = mutableListOf<String>()
            if (st > 0 || en > 0) {
                val trimExpr = buildString {
                    append("start=${st}ms")
                    if (en > st) append(":end=${en}ms")
                }
                chain += "atrim=$trimExpr"
                chain += "asetpts=PTS-STARTPTS"
            }
            if (loopShort && modeLongest && d in 1 until targetMs) {
                val sizeSamples = (44100L * d / 1000L).coerceAtLeast(1L)
                chain += "aloop=loop=-1:size=$sizeSamples"
            }
            if (modeLongest) chain += "apad"
            chain += "atrim=duration=${targetMs}ms"
            chain += "asetpts=PTS-STARTPTS"
            "[${i}:a]${chain.joinToString(",")}[a$i]"
        }

        val labels = (0 until inputs.size).joinToString("") { "[a$it]" }
        val mixMode = if (modeLongest) "longest" else "shortest"
        val fc = "${filters.joinToString(";")};${labels}amix=inputs=${inputs.size}:duration=$mixMode:normalize=0[out]"
        val bitrate = if (enc.defaultBitrateK > 0) "-b:a ${enc.defaultBitrateK}k" else ""
        val sampleArgs = FfmpegEngine.sampleArgsFor(format)
        return "-y $inPart -filter_complex \"$fc\" -map \"[out]\" -c:a ${enc.codec} $sampleArgs $bitrate \"$output\""
    }

    // --------------------------------------------------------------------
    // 伴奏提取（中置人声消除，快速立体声声道消除，非 AI）
    // --------------------------------------------------------------------

    /**
     * 伴奏提取（中置声道消除）。
     *
     * 原理：人声通常混在正中（左右声道内容相同），用 L-R 把中置成分相减消除。
     *
     * ⚠️ 两个声道的输出必须**同相**，都取 `c0-c1`。
     * 早期写成 `c0=0.5*c0-0.5*c1` / `c1=0.5*c1-0.5*c0`，
     * 后者恰好是前者的**负数**（左右互为反相）——
     * 手机外放会把左右混成单声道，一相加就归零，听起来"完全没声音"；
     * 插耳机才正常，所以这个 bug 极易漏掉。
     *
     * 双声道输出相同的差值信号，使用 alimiter 限制峰值。
     */
    fun accompaniment(input: String, output: String, format: String): String {
        val enc = FfmpegEngine.encoderFor(format) ?: FfmpegEngine.encoderFor("mp3")!!
        val bitrate = if (enc.defaultBitrateK > 0) "-b:a ${enc.defaultBitrateK}k" else ""
        return "-y -i \"$input\" -vn " +
            "-af \"pan=stereo|c0=c0-c1|c1=c0-c1,alimiter=limit=0.95:level=disabled\" " +
            "-c:a ${enc.codec} $bitrate \"$output\""
    }

    // --------------------------------------------------------------------
    // 音频拼接
    // --------------------------------------------------------------------

    /** 快速拼接：concat demuxer 流复制，要求各源编码一致；失败时回退兼容模式。 */
    fun audioConcatFast(listFile: String, output: String): String =
        "-y -f concat -safe 0 -i \"$listFile\" -c copy \"$output\""

    /** 兼容拼接：concat filter 重编码，支持不同编码/格式与片段裁剪。 */
    fun audioConcatCompatible(
        inputs: List<String>,
        output: String,
        format: String,
        trims: List<Pair<Long, Long>> = emptyList(),
    ): String {
        val enc = FfmpegEngine.encoderFor(format) ?: FfmpegEngine.encoderFor("m4a")!!
        val inPart = inputs.joinToString(" ") { "-i \"$it\"" }
        val parts = inputs.indices.map { i ->
            val (st, en) = trims.getOrElse(i) { 0L to 0L }
            val chain = mutableListOf<String>()
            if (st > 0 || en > 0) {
                val trimExpr = buildString {
                    append("start=${st}ms")
                    if (en > st) append(":end=${en}ms")
                }
                chain += "atrim=$trimExpr"
                chain += "asetpts=PTS-STARTPTS"
            }
            val label = if (chain.isEmpty()) "" else chain.joinToString(",") + ","
            "[${i}:a]$label[c$i]"
        }
        val labels = (0 until inputs.size).joinToString("") { "[c$it]" }
        val fc = "${parts.joinToString(";")};${labels}concat=n=${inputs.size}:v=0:a=1[out]"
        val bitrate = if (enc.defaultBitrateK > 0) "-b:a ${enc.defaultBitrateK}k" else ""
        val sampleArgs = FfmpegEngine.sampleArgsFor(format)
        return "-y $inPart -filter_complex \"$fc\" -map \"[out]\" -c:a ${enc.codec} $sampleArgs $bitrate \"$output\""
    }

    /** 生成 concat demuxer 所需的清单文件内容。 */
    fun concatListContent(paths: List<String>): String = buildString {
        paths.forEach { append("file '").append(it.replace("'", "'\\''")).append("'\n") }
    }

    // --------------------------------------------------------------------
    // 音频倒放
    // --------------------------------------------------------------------

    fun audioReverse(input: String, output: String, format: String): String {
        val enc = FfmpegEngine.encoderFor(format) ?: FfmpegEngine.encoderFor("m4a")!!
        val bitrate = if (enc.defaultBitrateK > 0) "-b:a ${enc.defaultBitrateK}k" else ""
        val sampleArgs = FfmpegEngine.sampleArgsFor(format)
        return "-y -i \"$input\" -vn -af areverse -c:a ${enc.codec} $sampleArgs $bitrate \"$output\""
    }

    // --------------------------------------------------------------------
    // 空间音频：两源各自下混单声道，分别放左 / 右声道
    // --------------------------------------------------------------------

    fun spatialAudio(
        inputs: List<String>,
        durationsMs: List<Long>,
        output: String,
        modeLongest: Boolean,
        format: String,
    ): String {
        val enc = FfmpegEngine.encoderFor(format) ?: FfmpegEngine.encoderFor("m4a")!!
        val targetMs = if (modeLongest) {
            (durationsMs.maxOrNull() ?: 0L)
        } else {
            (durationsMs.minOrNull() ?: 0L)
        }.coerceAtLeast(1L)
        val inPart = inputs.joinToString(" ") { "-i \"$it\"" }
        val pad = if (modeLongest) ",apad" else ""
        val l = "[0:a]pan=mono|c0=c0$pad,atrim=duration=${targetMs}ms,asetpts=PTS-STARTPTS[l]"
        val r = "[1:a]pan=mono|c0=c0$pad,atrim=duration=${targetMs}ms,asetpts=PTS-STARTPTS[r]"
        val fc = "$l;$r;[l][r]join=inputs=2:channel_layout=stereo[out]"
        val bitrate = if (enc.defaultBitrateK > 0) "-b:a ${enc.defaultBitrateK}k" else ""
        val sampleArgs = FfmpegEngine.sampleArgsFor(format)
        return "-y $inPart -filter_complex \"$fc\" -map \"[out]\" -c:a ${enc.codec} $sampleArgs $bitrate \"$output\""
    }

    // --------------------------------------------------------------------
    // 生成空白音频（毫秒精度）
    // --------------------------------------------------------------------

    fun blankAudio(output: String, durationMs: Long, format: String): String {
        val enc = FfmpegEngine.encoderFor(format) ?: FfmpegEngine.encoderFor("wav")!!
        val sec = fmt(durationMs / 1000.0)
        val bitrate = if (enc.defaultBitrateK > 0) "-b:a ${enc.defaultBitrateK}k" else ""
        return "-y -f lavfi -i anullsrc=r=44100:cl=stereo -t $sec -c:a ${enc.codec} $bitrate \"$output\""
    }

    // --------------------------------------------------------------------
    // 视频
    // --------------------------------------------------------------------

    /**
     * 视频编码器对（视频编码, 音频编码）。
     * 注意：LGPL 版 ffmpeg-kit-full 不含 libx264（GPL），H.264 编码用 libopenh264；
     * libopenh264 不支持 -preset 参数，只支持 baseline profile + 码率控制。
     */
    private fun videoCodecs(ext: String): Pair<String, String> = when (ext.lowercase()) {
        "webm" -> "libvpx-vp9" to "libopus"
        else -> "libopenh264" to "aac" // mp4 / mov / mkv
    }

    fun videoCompress(
        input: String,
        output: String,
        resolution: String?,
        bitrateK: Int,
        sourceExt: String,
    ): String {
        val vf = when (resolution) {
            "1080p" -> "-vf scale=-2:1080"
            "720p" -> "-vf scale=-2:720"
            "480p" -> "-vf scale=-2:480"
            else -> ""
        }
        val (vcodec, acodec) = videoCodecs(sourceExt)
        val faststart = if (sourceExt.lowercase() in setOf("mp4", "mov")) "-movflags +faststart" else ""
        return "-y -i \"$input\" $vf -c:v $vcodec -b:v ${bitrateK}k -pix_fmt yuv420p " +
            "-c:a $acodec -b:a 128k $faststart \"$output\""
    }

    fun videoExtractAudio(input: String, output: String, format: String): String {
        val enc = FfmpegEngine.encoderFor(format) ?: FfmpegEngine.encoderFor("mp3")!!
        val bitrate = if (enc.defaultBitrateK > 0) "-b:a ${enc.defaultBitrateK}k" else ""
        return "-y -i \"$input\" -vn -map_metadata 0 -c:a ${enc.codec} $bitrate \"$output\""
    }

    fun videoChangeBgm(
        video: String,
        audio: String,
        videoDurMs: Long,
        audioDurMs: Long,
        output: String,
        loopBgm: Boolean,
        videoVolume: Float,
        bgmVolume: Float,
        sourceExt: String,
    ): String {
        val (_, acodec) = videoCodecs(sourceExt)
        val bgmChain = mutableListOf<String>()
        if (loopBgm && audioDurMs > 0 && audioDurMs < videoDurMs) {
            bgmChain += "aloop=loop=-1:size=${(44100L * audioDurMs / 1000L).coerceAtLeast(1L)}"
        }
        bgmChain += "volume=${fmt(bgmVolume.toDouble())}"
        bgmChain += "apad"
        bgmChain += "atrim=duration=${videoDurMs.coerceAtLeast(1L)}ms"
        val fc = "[0:a]volume=${fmt(videoVolume.toDouble())}[orig];" +
            "[1:a]${bgmChain.joinToString(",")}[bgm];" +
            "[orig][bgm]amix=inputs=2:duration=first:normalize=0[mixed]"
        return "-y -i \"$video\" -i \"$audio\" -filter_complex \"$fc\" " +
            "-map 0:v -map \"[mixed]\" -c:v copy -c:a $acodec -b:a 128k \"$output\""
    }

    /**
     * 视频裁剪 —— 流复制（不重编码）。
     *
     * 用 `-c copy` 只搬运已编码的数据：
     * - 画质**完全无损**（不重新压缩，源是什么画质就是什么画质）
     * - 体积按裁剪时长比例缩小（源码率保持不变）
     * - 速度快（无需解码/编码，几乎瞬时）
     *
     * 代价：切割点只能落在关键帧上，起止时刻可能有 1~2 秒偏差。
     * `-ss` 放在 `-i` 之前做输入定位（更快），`-avoid_negative_ts make_zero`
     * 避免时间戳为负导致部分播放器异常。
     */
    fun videoTrim(
        input: String,
        output: String,
        startMs: Long,
        endMs: Long,
        sourceExt: String,
    ): String {
        val ss = fmt(startMs / 1000.0)
        val dur = fmt((endMs - startMs).coerceAtLeast(1L) / 1000.0)
        return "-y -ss $ss -i \"$input\" -t $dur -c copy -avoid_negative_ts make_zero \"$output\""
    }

    /**
     * 视频裁剪（流复制）的输出体积预估。
     *
     * 流复制保持源码率不变，所以体积与裁剪时长成正比：
     * `源大小 × 裁剪时长 / 源时长`。
     */
    fun estimateVideoTrimCopySize(
        sourceSize: Long,
        sourceDurationMs: Long,
        trimDurationMs: Long,
    ): Long {
        if (sourceSize <= 0 || sourceDurationMs <= 0 || trimDurationMs <= 0) return 0L
        return (sourceSize.toDouble() * trimDurationMs / sourceDurationMs).toLong()
    }

    /**
     * 水印配置。
     *
     * 所有尺寸都用**归一化比例**（0..1）而不是绝对像素，这样同一套配置
     * 可以适配任意分辨率，预览与导出观感一致：
     * - `xPercent = 0` → 贴左；`1` → 贴右；`0.5` → 居中
     * - `fontHeightPercent` → 字号占视频高度的比例
     * - `widthPercent` → 图片水印宽度占视频宽度的比例
     *
     * 换算到 FFmpeg：`x=(main_w-overlay_w)*P`，
     * 表示"水印在可用宽度内的相对位置"，与预览画布拖拽结果一致。
     */
    data class WatermarkSpec(
        val type: String,           // "text" / "image"
        val text: String = "",
        val color: String = "#FFFFFF",
        /** 字号占视频高度的比例（0.01~0.2） */
        val fontHeightPercent: Float = 0.05f,
        val alpha: Float = 1f,
        val imagePath: String? = null,
        /** 水平位置比例 0..1（0=贴左，1=贴右） */
        val xPercent: Float = 0.5f,
        /** 垂直位置比例 0..1（0=贴顶，1=贴底） */
        val yPercent: Float = 0.5f,
        /** 图片水印宽度占视频宽度的比例 0..1 */
        val widthPercent: Float = 0.25f,
        val videoWidth: Int = 1080,
        val videoHeight: Int = 1920,
    )

    fun videoWatermark(
        input: String,
        output: String,
        wm: WatermarkSpec,
        sourceExt: String,
    ): String {
        val (vcodec, acodec) = videoCodecs(sourceExt)
        val px = fmt(wm.xPercent.coerceIn(0f, 1f).toDouble())
        val py = fmt(wm.yPercent.coerceIn(0f, 1f).toDouble())
        val vw = wm.videoWidth.coerceAtLeast(2)
        val vh = wm.videoHeight.coerceAtLeast(2)
        return if (wm.type == "image" && wm.imagePath != null) {
            // 水印宽度按视频宽度比例换算成像素，保证不同分辨率下观感一致
            val targetW = (vw * wm.widthPercent.coerceIn(0.02f, 1f)).toInt().coerceAtLeast(16)
            val fc = "[1:v]scale=$targetW:-1[logo];" +
                "[0:v][logo]overlay=x='(main_w-overlay_w)*$px':y='(main_h-overlay_h)*$py'[out]"
            "-y -i \"$input\" -i \"${wm.imagePath}\" -filter_complex \"$fc\" " +
                "-map \"[out]\" -map 0:a? -c:v $vcodec -b:v ${VIDEO_ENCODE_BITRATE_K}k -pix_fmt yuv420p " +
                "-c:a $acodec -b:a ${VIDEO_AUDIO_BITRATE_K}k \"$output\""
        } else {
            val font = findFontFile()
            val escaped = escapeDrawtext(wm.text)
            val color = drawtextColor(wm.color, wm.alpha)
            // 字号按视频高度比例换算，避免 4K 视频里 48px 小得看不见
            val fontPx = (vh * wm.fontHeightPercent.coerceIn(0.01f, 0.3f)).toInt().coerceAtLeast(8)
            // drawtext 用 text_w/text_h 表示文字包围盒尺寸
            val vf = "drawtext=fontfile='$font':text='$escaped':fontcolor=$color:" +
                "fontsize=$fontPx:x='(w-text_w)*$px':y='(h-text_h)*$py'"
            "-y -i \"$input\" -vf \"$vf\" -c:v $vcodec -b:v ${VIDEO_ENCODE_BITRATE_K}k -pix_fmt yuv420p " +
                "-c:a $acodec -b:a ${VIDEO_AUDIO_BITRATE_K}k \"$output\""
        }
    }

    private fun findFontFile(): String {
        val candidates = listOf(
            "/system/fonts/NotoSansCJK-Regular.ttc",
            "/system/fonts/NotoSansCJK-Bold.ttc",
            "/system/fonts/DroidSansFallback.ttf",
            "/system/fonts/DroidSans.ttf",
        )
        return candidates.firstOrNull { File(it).exists() } ?: candidates.last()
    }

    private fun escapeDrawtext(s: String): String = s
        .replace("\\", "\\\\")
        .replace(":", "\\:")
        .replace("'", "\\'")
        .replace("%", "\\%")

    private fun drawtextColor(color: String, alpha: Float): String {
        val hex = color.removePrefix("#").take(6).ifEmpty { "FFFFFF" }
        return "0x$hex@${String.format(Locale.US, "%.2f", alpha.coerceIn(0f, 1f))}"
    }
}
