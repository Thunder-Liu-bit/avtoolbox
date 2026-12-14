package com.avtoolbox.app.util

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream

/**
 * 文件与命名相关工具。
 */
object FileUtil {

    /** 从 content:// URI 读取展示名称与大小。 */
    fun queryDisplayName(resolver: ContentResolver, uri: Uri): String {
        resolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) {
                return c.getString(idx) ?: ""
            }
        }
        return uri.lastPathSegment ?: ""
    }

    fun querySize(resolver: ContentResolver, uri: Uri): Long {
        resolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.SIZE)
            if (idx >= 0 && c.moveToFirst()) {
                return c.getLong(idx)
            }
        }
        return -1L
    }

    /** 主名（不含扩展名）。 */
    fun baseName(name: String): String = name.substringBeforeLast('.', name)

    /** 扩展名（小写，不含点）。 */
    fun extension(name: String): String = name.substringAfterLast('.', "").lowercase()

    /**
     * 单输入命名规则：源文件主名 + 功能名。
     * 若重名则追加序号。
     */
    fun singleInputName(sourceName: String, featureTitle: String, extension: String): String {
        val base = baseName(sourceName) + featureTitle
        return base + "." + extension
    }

    /**
     * 多输入缺省命名规则：功能名 + 编号。
     *
     * @param index 编号（从 1 开始）
     */
    fun multiInputDefaultName(featureTitle: String, index: Int, extension: String): String {
        return String.format("%s%03d.%s", featureTitle, index, extension)
    }

    /**
     * 多输入缺省命名：功能名 + 自增编号。
     *
     * 新建任务时若直接用 001，已存在同名文件时系统会自动加 " (1)"，
     * 但那不是我们期望的 002。真正的编号应当来自历史记录数量。
     *
     * @param existingCount 已有同名作品的数量（用于推算下一个编号）
     */
    fun multiInputDefaultName(
        featureTitle: String,
        existingCount: Int,
        extension: String,
        startIndex: Int = 1,
    ): String {
        val next = startIndex + existingCount.coerceAtLeast(0)
        return multiInputDefaultName(featureTitle, next, extension)
    }

    /**
     * 替换文件名中的扩展名（保持主名不变）。
     * 用于切换输出格式时同步文件名后缀，避免出现"内容是 FLAC、名字却是 .m4a"。
     */
    fun replaceExtension(fileName: String, newExt: String): String {
        if (newExt.isBlank()) return fileName
        val ext = extension(fileName)
        if (ext.equals(newExt, ignoreCase = true)) return fileName
        return if (ext.isBlank()) "$fileName.$newExt" else "${baseName(fileName)}.$newExt"
    }

    /** 确保不覆盖已有文件：重名时追加 (n)。 */
    fun avoidCollision(directory: File, desired: String): String {
        if (!File(directory, desired).exists()) return desired
        val base = baseName(desired)
        val ext = extension(desired)
        var i = 1
        while (true) {
            val candidate = "$base($i).$ext"
            if (!File(directory, candidate).exists()) return candidate
            i++
        }
    }

    /** 将 content:// 复制到私有工作目录，返回副本文件。 */
    fun copyToWorkspace(context: Context, uri: Uri, targetName: String): File? {
        return try {
            val dir = workspaceDir(context)
            if (!dir.exists()) dir.mkdirs()
            val out = File(dir, targetName)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(out).use { output -> input.copyTo(output) }
            }
            out
        } catch (e: Exception) {
            null
        }
    }

    fun workspaceDir(context: Context): File =
        File(context.filesDir, "workspace")

    fun clearWorkspace(context: Context) {
        workspaceDir(context).listFiles()?.forEach { it.delete() }
    }
}
