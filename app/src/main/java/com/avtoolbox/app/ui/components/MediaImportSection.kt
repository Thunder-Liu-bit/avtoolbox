package com.avtoolbox.app.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.avtoolbox.app.media.MediaItem
import com.avtoolbox.app.media.MediaLibrary
import com.avtoolbox.app.media.rememberThumbnail
import com.avtoolbox.app.util.FileUtil
import com.avtoolbox.app.util.formatDuration
import com.avtoolbox.app.util.formatSize

/**
 * 通用导入区：一个"选择文件"按钮 + 两种来源（系统选择器 / 应用内媒体库）。
 * 封装运行时权限申请，供所有功能页复用。
 *
 * @param kind "audio" / "video" / "image"
 * @param label 按钮文字，如"选择音频文件"
 * @param allowMultiple 系统选择器是否允许多选（应用内媒体库始终单选逐次添加）
 * @param onPicked 选中后的回调（uri, 名称, 大小, 时长）
 */
@Composable
fun MediaImportSection(
    kind: String,
    label: String,
    allowMultiple: Boolean = false,
    onPicked: (uri: Uri, name: String, size: Long, durationMs: Long) -> Unit,
) {
    val context = LocalContext.current
    var showImportDialog by remember { mutableStateOf(false) }
    var showLibraryDialog by remember { mutableStateOf(false) }
    var libraryItems by remember { mutableStateOf<List<MediaItem>>(emptyList()) }

    val mimeArray = when (kind) {
        "video" -> arrayOf("video/*")
        "image" -> arrayOf("image/*")
        else -> arrayOf("audio/*")
    }

    val systemPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        uris.forEach { u ->
            try {
                context.contentResolver.takePersistableUriPermission(
                    u, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            val name = FileUtil.queryDisplayName(context.contentResolver, u)
            val size = FileUtil.querySize(context.contentResolver, u)
            onPicked(u, name, size, 0L)
        }
    }

    val permission = when {
        Build.VERSION.SDK_INT >= 33 -> when (kind) {
            "video" -> Manifest.permission.READ_MEDIA_VIDEO
            "image" -> Manifest.permission.READ_MEDIA_IMAGES
            else -> Manifest.permission.READ_MEDIA_AUDIO
        }
        else -> Manifest.permission.READ_EXTERNAL_STORAGE
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            libraryItems = queryLibrary(context, kind)
            showLibraryDialog = true
        }
    }

    fun openLibrary() {
        if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) {
            libraryItems = queryLibrary(context, kind)
            showLibraryDialog = true
        } else {
            permissionLauncher.launch(permission)
        }
    }

    OutlinedButton(
        onClick = { showImportDialog = true },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(if (allowMultiple) "$label（可多选）" else label)
    }

    if (showImportDialog) {
        ImportPickerDialog(
            title = label,
            mediaKindLabel = when (kind) {
                "video" -> "视频"
                "image" -> "图片"
                else -> "音频"
            },
            onPickSystem = {
                showImportDialog = false
                systemPicker.launch(mimeArray)
            },
            onPickLibrary = {
                showImportDialog = false
                openLibrary()
            },
            onDismiss = { showImportDialog = false },
        )
    }

    if (showLibraryDialog) {
        val dialogTitle = when (kind) {
            "video" -> "选择视频"
            "image" -> "选择图片"
            else -> "选择音频"
        }
        AlertDialog(
            onDismissRequest = { showLibraryDialog = false },
            title = { Text(dialogTitle) },
            text = {
                if (libraryItems.isEmpty()) {
                    Text("未找到${if (kind == "video") "视频" else if (kind == "image") "图片" else "音频"}，请使用系统文件选择器。")
                } else if (kind == "audio") {
                    // 音频无缩略图价值，保持紧凑列表
                    LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                        items(libraryItems.size) { i ->
                            val item = libraryItems[i]
                            ListItem(
                                headlineContent = {
                                    Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                },
                                supportingContent = {
                                    Text(formatSize(item.sizeBytes) + " · " + formatDuration(item.durationMs))
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onPicked(item.uri, item.name, item.sizeBytes, item.durationMs)
                                        showLibraryDialog = false
                                    },
                            )
                        }
                    }
                } else {
                    // 视频/图片：相册式缩略图网格
                    MediaGrid(
                        items = libraryItems,
                        showDuration = kind == "video",
                        onPicked = { item ->
                            onPicked(item.uri, item.name, item.sizeBytes, item.durationMs)
                            showLibraryDialog = false
                        },
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showLibraryDialog = false }) { Text("取消") }
            },
        )
    }
}

private fun queryLibrary(context: android.content.Context, kind: String): List<MediaItem> =
    when (kind) {
        "video" -> MediaLibrary.queryVideo(context)
        "image" -> MediaLibrary.queryImages(context)
        else -> MediaLibrary.queryAudio(context)
    }

/** 相册式缩略图网格。 */
@Composable
private fun MediaGrid(
    items: List<MediaItem>,
    showDuration: Boolean,
    onPicked: (MediaItem) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.heightIn(max = 420.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(items, key = { it.uri.toString() }) { item ->
            MediaGridCell(item = item, showDuration = showDuration, onClick = { onPicked(item) })
        }
    }
}

@Composable
private fun MediaGridCell(
    item: MediaItem,
    showDuration: Boolean,
    onClick: () -> Unit,
) {
    val thumb = rememberThumbnail(item.uri, 320)
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            val image = thumb
            if (image != null) {
                // 注意：Coil 的 AsyncImage 不接受 ImageBitmap，这里必须用 Compose 原生 Image
                androidx.compose.foundation.Image(
                    bitmap = image,
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.BrokenImage,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(28.dp),
                )
            }
            if (showDuration) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(3.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = formatDuration(item.durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = androidx.compose.ui.graphics.Color.White,
                    )
                }
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = item.name,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Start,
        )
        Text(
            text = formatSize(item.sizeBytes),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}
