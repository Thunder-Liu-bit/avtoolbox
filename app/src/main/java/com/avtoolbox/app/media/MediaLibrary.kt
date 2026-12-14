package com.avtoolbox.app.media

import android.content.Context
import android.provider.MediaStore

/**
 * 应用内媒体库条目。
 */
data class MediaItem(
    val uri: android.net.Uri,
    val name: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val mimeType: String,
    val dateAdded: Long,
) {
    val extension: String
        get() = name.substringAfterLast('.', "").lowercase()
}

/**
 * 应用内媒体库查询：音频 + 视频。
 */
object MediaLibrary {

    fun queryAudio(context: Context): List<MediaItem> {
        return queryMedia(
            context,
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        )
    }

    fun queryVideo(context: Context): List<MediaItem> {
        return queryMedia(
            context,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
        )
    }

    /** 相册图片（供图片水印选取素材）。 */
    fun queryImages(context: Context): List<MediaItem> {
        return queryMedia(
            context,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        )
    }

    private fun queryMedia(context: Context, collection: android.net.Uri): List<MediaItem> {
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DURATION,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.DATE_ADDED,
        )
        val result = mutableListOf<MediaItem>()
        context.contentResolver.query(
            collection, projection, null, null,
            "${MediaStore.MediaColumns.DISPLAY_NAME} ASC"
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val durCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
            val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
            val dateCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val uri = android.net.Uri.withAppendedPath(collection, id.toString())
                result.add(
                    MediaItem(
                        uri = uri,
                        name = cursor.getString(nameCol) ?: "未知",
                        sizeBytes = cursor.getLong(sizeCol),
                        durationMs = cursor.getLong(durCol),
                        mimeType = cursor.getString(mimeCol) ?: "media/*",
                        dateAdded = cursor.getLong(dateCol),
                    )
                )
            }
        }
        return result
    }

    /**
     * 按文件名反查 MediaStore 中的 Uri。
     *
     * 用途：老版本的作品记录没有保存 uri（数据库 v1→v2 迁移新增的字段），
     * 靠文件名把它们重新关联起来，使其仍可播放 / 可删除源文件。
     *
     * @param kind "audio" / "video"
     */
    fun findUriByName(context: Context, fileName: String, kind: String): android.net.Uri? {
        val collection = if (kind == "video") {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(MediaStore.MediaColumns._ID)
        try {
            context.contentResolver.query(
                collection, projection,
                "${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
                arrayOf(fileName),
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(0)
                    return android.net.Uri.withAppendedPath(collection, id.toString())
                }
            }
        } catch (_: Exception) {
        }
        return null
    }
}
