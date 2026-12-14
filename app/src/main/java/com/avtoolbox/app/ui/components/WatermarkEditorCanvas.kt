package com.avtoolbox.app.ui.components

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * 视频水印可视化编辑器。
 *
 * 在视频首帧上叠加水印，用户直接用手拖到目标位置。
 * 位置以归一化比例（0..1）回传，与 FFmpeg 的
 * `overlay=x=(main_w-overlay_w)*P` 表达式一一对应 —— 预览所见即导出所得。
 *
 * 画布比例严格按视频真实宽高，不用固定 16:9：
 * 否则非 16:9 视频 Fit 后出现黑边，预览坐标系与视频坐标系不重合，
 * 拖到的位置导出后会偏移。
 */
@Composable
fun WatermarkEditorCanvas(
    videoUri: Uri?,
    videoWidth: Int,
    videoHeight: Int,
    xPercent: Float,
    yPercent: Float,
    widthPercent: Float,
    watermarkText: String,
    watermarkImageUri: Uri?,
    isImageType: Boolean,
    fontHeightPercent: Float,
    fontColor: Color,
    alpha: Float,
    onPositionChange: (Float, Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    // 视频首帧（异步解码，避免主线程卡顿）
    var frame by remember(videoUri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(videoUri) {
        frame = withContext(Dispatchers.IO) {
            videoUri?.let { uri ->
                runCatching {
                    MediaMetadataRetriever().use { r ->
                        r.setDataSource(context, uri)
                        r.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    }
                }.getOrNull()
            }
        }
    }

    // 拖动中的临时像素偏移，松手后清零并把结果换算成比例提交
    var dragDx by remember { mutableStateOf(0f) }
    var dragDy by remember { mutableStateOf(0f) }

    val aspectRatio = if (videoWidth > 0 && videoHeight > 0) {
        videoHeight.toFloat() / videoWidth.toFloat()
    } else 9f / 16f

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black),
    ) {
        val canvasWpx = constraints.maxWidth.toFloat()
        val canvasHpx = canvasWpx * aspectRatio

        // 预览宽 → 视频宽的缩放比（仅图片水印需要）
        val scaleFactor = if (videoWidth > 0) canvasWpx / videoWidth else 1f

        // 水印在预览中的尺寸（像素）
        val wmWpx = if (isImageType) canvasWpx * widthPercent else 0f
        // 字号直接按画布高度的比例算 —— 与导出时"视频高度的比例"完全对应
        val previewFontPx = (canvasHpx * fontHeightPercent).coerceAtLeast(6f)
        val wmHpx = if (isImageType) wmWpx * 0.75f else previewFontPx * 1.2f

        // 与 FFmpeg 的 main_w-overlay_w / main_h-overlay_h 完全一致
        val availW = (canvasWpx - wmWpx).coerceAtLeast(1f)
        val availH = (canvasHpx - wmHpx).coerceAtLeast(1f)

        val posX = (availW * xPercent + dragDx).coerceIn(0f, availW)
        val posY = (availH * yPercent + dragDy).coerceIn(0f, availH)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(with(density) { canvasHpx.toDp() }),
        ) {
            // 背景：视频首帧
            frame?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "视频预览",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize(),
                )
            } ?: Text(
                text = "正在读取画面…",
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 13.sp,
                modifier = Modifier.align(Alignment.Center),
            )

            // 水印层（绝对定位到 TopStart 再偏移）
            // padding 用来扩大触摸热区：水印本身可能只有几十像素，
            // 不扩充的话手指很难正好按在文字上。offset 里减去同样的量做补偿，
            // 保证内容仍然精确落在 posX/posY。
            val touchPad = 14.dp
            val touchPadPx = with(density) { touchPad.toPx() }
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset {
                        IntOffset((posX - touchPadPx).roundToInt(), (posY - touchPadPx).roundToInt())
                    }
                    .pointerInput(availW, availH, xPercent, yPercent) {
                        detectDragGestures(
                            onDragEnd = {
                                val fx = (availW * xPercent + dragDx).coerceIn(0f, availW)
                                val fy = (availH * yPercent + dragDy).coerceIn(0f, availH)
                                onPositionChange(fx / availW, fy / availH)
                                dragDx = 0f
                                dragDy = 0f
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                dragDx += amount.x
                                dragDy += amount.y
                            },
                        )
                    }
                    .border(
                        width = 1.dp,
                        color = Color.White.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(4.dp),
                    )
                    .padding(touchPad),
            ) {
                if (isImageType) {
                    if (watermarkImageUri != null) {
                        AsyncImage(
                            model = watermarkImageUri,
                            contentDescription = "水印图片",
                            contentScale = ContentScale.Fit,
                            alpha = alpha,
                            modifier = Modifier.size(with(density) { wmWpx.toDp() }),
                        )
                    } else {
                        Text(
                            text = "请选择水印图片",
                            color = Color.White.copy(alpha = 0.5f),
                            fontSize = 12.sp,
                        )
                    }
                } else {
                    Text(
                        text = watermarkText.ifBlank { "水印文字" },
                        color = fontColor.copy(alpha = alpha),
                        fontSize = with(density) { previewFontPx.toSp() },
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}
