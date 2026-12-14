package com.avtoolbox.app.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 媒体缩略图加载：优先用系统 API 生成（快且省电），失败时回退到
 * MediaMetadataRetriever 抽帧。
 *
 * 系统 API：
 * - API 29+：`ContentResolver.loadThumbnail(uri, Size, null)`
 * - 更早版本：MediaStore.Video.Thumbnails.getThumbnail / Images.Thumbnails
 */
object ThumbnailLoader {

    private val cache = LruCache<String, Bitmap>(24)

    private fun cacheKey(uri: Uri, size: Int) = "$uri@$size"

    suspend fun load(context: Context, uri: Uri, size: Int): Bitmap? {
        val key = cacheKey(uri, size)
        cache.get(key)?.let { return it }

        val bitmap = withContext(Dispatchers.IO) {
            loadFromSystem(context, uri, size) ?: loadFromRetriever(context, uri)
        }
        if (bitmap != null) cache.put(key, bitmap)
        return bitmap
    }

    private fun loadFromSystem(context: Context, uri: Uri, size: Int): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.contentResolver.loadThumbnail(uri, android.util.Size(size, size), null)
        } else {
            val id = uri.lastPathSegment?.toLongOrNull()
            if (id != null) {
                android.provider.MediaStore.Video.Thumbnails.getThumbnail(
                    context.contentResolver, id,
                    android.provider.MediaStore.Video.Thumbnails.MINI_KIND, null
                ) ?: android.provider.MediaStore.Images.Thumbnails.getThumbnail(
                    context.contentResolver, id,
                    android.provider.MediaStore.Images.Thumbnails.MINI_KIND, null
                )
            } else null
        }
    } catch (_: Throwable) {
        null
    }

    /** 回退：用 MediaMetadataRetriever 从视频里抽一帧。 */
    private fun loadFromRetriever(context: Context, uri: Uri): Bitmap? = try {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            retriever.frameAtTime
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    } catch (_: Throwable) {
        null
    }
}

/**
 * 记住某个 Uri 的缩略图，加载中显示占位块。
 */
@Composable
fun rememberThumbnail(uri: Uri?, size: Int): ImageBitmap? {
    val context = LocalContext.current
    var bitmap by remember(uri, size) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(uri, size) {
        bitmap = if (uri == null) {
            null
        } else {
            ThumbnailLoader.load(context, uri, size)?.asImageBitmap()
        }
    }
    return bitmap
}
