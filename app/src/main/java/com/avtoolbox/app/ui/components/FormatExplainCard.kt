package com.avtoolbox.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.avtoolbox.app.processing.FfmpegEngine

/**
 * 格式说明卡片：解释目标格式与数值的含义。
 * 对应需求中「有一定的文字说明讲解数值、格式的意义」。
 *
 * 关键点：明确区分「容器格式」（.m4a/.wav/.flac/.ogg 是文件外壳）和
 * 「编码格式」（AAC/PCM/FLAC/Vorbis 是壳里装的数据），避免"关于 M4A 却在讲 AAC"的困惑。
 */
@Composable
fun FormatExplainCard(
    format: String,
    modifier: Modifier = Modifier,
) {
    val encoder = FfmpegEngine.encoderFor(format)
    val fmt = format.lowercase()

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "关于 ${fmt.uppercase()}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(8.dp))

            if (encoder == null) {
                Text(
                    text = "选择目标音频格式后可查看说明。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }

            // 1) 这个格式是什么
            Text(
                text = encoder.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(10.dp))

            // 2) 容器与编码的关系（只对"容器 ≠ 编码"的格式说明）
            if (fmt == "m4a" || fmt == "aac" || fmt == "ogg") {
                LabeledLine(
                    label = "格式关系",
                    value = when (fmt) {
                        "m4a" -> "文件后缀 .m4a 表示容器，内部音频编码为 AAC（Apple Lossless 不是一回事，这里是有损 AAC）。"
                        "aac" -> "文件后缀 .aac 直接存放 AAC 编码数据，没有容器包裹。"
                        else -> "文件后缀 .ogg 是容器，内部音频编码为 Vorbis。"
                    }
                )
            }

            // 3) 码率 / 体积的实用解释
            if (encoder.defaultBitrateK > 0) {
                LabeledLine(
                    label = "码率与体积",
                    value = "本工具默认 ${encoder.defaultBitrateK} kbps。"
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "码率指每秒用多少 kilobit 存声音，直接决定体积。"
                    + "人声/流行：96～128 kbps 足够；" +
                    "古典/器乐：160～192 kbps 更稳；" +
                    "320 kbps 提升有限，除非母带本身有瑕疵。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LabeledLine(
                    label = "体积",
                    value = "无损格式不丢弃任何声音数据，体积由时长和采样率决定："
                        + "每分钟立体声约 10 MB（44.1 kHz/16 bit），10 分钟约 100 MB。"
                )
            }

            // 4) 兼容性提示（只对有坑的格式说）
            val compat = when (fmt) {
                "m4a" -> "少数老旧设备或车机不支持 M4A，若要最大兼容性请选 MP3。"
                "aac" -> "少数播放器不识别裸 .aac 文件，遇到播放问题请改用 M4A。"
                "ogg" -> "部分老旧安卓设备与车机不支持 OGG。"
                "flac" -> "FLAC 兼容性好，但部分车机与蓝牙音箱不支持无损格式。"
                else -> null
            }
            if (compat != null) {
                Spacer(Modifier.height(10.dp))
                LabeledLine(label = "兼容性", value = compat)
            }
        }
    }
}

@Composable
private fun LabeledLine(label: String, value: String) {
    Text(
        text = "$label：$value",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
