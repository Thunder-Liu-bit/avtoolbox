package com.avtoolbox.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 作品集记录：只保存已成功发布的输出结果。
 */
@Entity(tableName = "works")
data class WorkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,               // 展示名称
    val fileName: String,            // 实际文件名
    val featureTitle: String,        // 来源功能名
    val kind: String,                // "audio" / "video"
    val format: String,              // 扩展名，如 mp3 / mp4
    val sizeBytes: Long,
    val durationMs: Long,
    val resolution: String?,         // 视频：宽x高
    val sourceName: String,          // 来源文件主名（多输入则为空或摘要）
    val createdAt: Long,
    val detail: String,              // 参数摘要
    /** MediaStore 中的产物 URI，用于播放 / 删除源文件 */
    val uri: String? = null,
    /** 是否由本应用创建（可安全删除源文件） */
    val owned: Boolean = true,
)
