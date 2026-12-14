package com.avtoolbox.app.ui.screens.works

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import com.avtoolbox.app.data.WorkEntity
import com.avtoolbox.app.ui.components.AudioPreviewPlayer
import com.avtoolbox.app.util.formatSize

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorksScreen(viewModel: WorksViewModel = viewModel()) {
    val works by viewModel.works.collectAsState(initial = emptyList())
    val selectedIds by viewModel.selectedIds.collectAsState()
    val selectionMode by viewModel.selectionMode.collectAsState()
    val context = LocalContext.current

    // 正在播放的作品
    var playing by remember { mutableStateOf<WorkEntity?>(null) }
    // 待删除的作品（待确认）
    var pendingDelete by remember { mutableStateOf<List<WorkEntity>?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (selectionMode) "已选 ${selectedIds.size} 项"
                        else "作品集"
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                navigationIcon = {
                    if (selectionMode) {
                        IconButton(onClick = { viewModel.clearSelection() }) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "退出多选",
                                tint = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                },
                actions = {
                    if (works.isNotEmpty()) {
                        if (selectionMode) {
                            TextButton(onClick = { viewModel.selectAll() }) {
                                Text("全选", color = MaterialTheme.colorScheme.onPrimary)
                            }
                            IconButton(
                                onClick = {
                                    val selected = works.filter { it.id in selectedIds }
                                    if (selected.isNotEmpty()) pendingDelete = selected
                                },
                                enabled = selectedIds.isNotEmpty(),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = "删除所选",
                                    tint = if (selectedIds.isNotEmpty())
                                        MaterialTheme.colorScheme.onPrimary
                                    else
                                        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.4f),
                                )
                            }
                        } else {
                            IconButton(onClick = { viewModel.setSelectionMode(true) }) {
                                Icon(
                                    imageVector = Icons.Filled.CheckBoxOutlineBlank,
                                    contentDescription = "批量选择",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                )
                            }
                        }
                    }
                },
            )
        }
    ) { padding ->
        if (works.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "还没有作品，去首页试试吧",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { Spacer(Modifier.height(4.dp)) }
                items(works, key = { it.id }) { work ->
                    val isSelected = work.id in selectedIds
                    // 老记录没有 uri 字段时按文件名反查，查得到才提示可播放
                    var playable by remember(work.id) { mutableStateOf<Uri?>(null) }
                    LaunchedEffect(work.id) {
                        playable = viewModel.resolveUri(work)
                    }
                    WorkCard(
                        work = work,
                        selectionMode = selectionMode,
                        selected = isSelected,
                        playable = playable != null,
                        onClick = {
                            if (selectionMode) {
                                viewModel.toggleSelection(work.id)
                            } else if (playable != null) {
                                // 点击卡片直接播放
                                playing = work
                            }
                        },
                        onToggleSelect = { viewModel.toggleSelection(work.id) },
                        onDelete = { pendingDelete = listOf(work) },
                    )
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }

    // ---- 播放弹窗 ----
    playing?.let { work ->
        PlayDialog(
            work = work,
            uri = viewModel.resolveUri(work),
            onDismiss = { playing = null },
        )
    }

    // ---- 删除确认弹窗 ----
    pendingDelete?.let { targets ->
        DeleteConfirmDialog(
            count = targets.size,
            onDismiss = { pendingDelete = null },
            onConfirm = { deleteFile ->
                viewModel.delete(targets, deleteFile)
                pendingDelete = null
            },
        )
    }
}

@Composable
private fun WorkCard(
    work: WorkEntity,
    selectionMode: Boolean,
    selected: Boolean,
    playable: Boolean,
    onClick: () -> Unit,
    onToggleSelect: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectionMode) {
                Icon(
                    imageVector = if (selected) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                    contentDescription = if (selected) "取消选择" else "选择",
                    tint = if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(24.dp)
                        .clickable(onClick = onToggleSelect),
                )
                Spacer(Modifier.width(12.dp))
            } else {
                Icon(
                    imageVector = if (work.kind == "video") Icons.Filled.Movie else Icons.Filled.Audiotrack,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.width(32.dp),
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = work.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${work.featureTitle} · ${formatSize(work.sizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // 提示可播放
                if (!selectionMode && playable) {
                    Text(
                        text = "点击播放",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (!selectionMode) {
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = "删除",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** 播放弹窗：音频用内置播放器，视频用系统播放器。 */
@Composable
private fun PlayDialog(work: WorkEntity, uri: Uri?, onDismiss: () -> Unit) {
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(work.title) },
        text = {
            Column {
                Text(
                    text = "${work.featureTitle} · ${formatSize(work.sizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                if (uri == null) {
                    Text("该记录没有保存文件路径，无法播放。")
                } else if (work.kind == "video") {
                    // 视频交给系统播放器
                    OutlinedButton(
                        onClick = {
                            try {
                                val intent = android.content.Intent(
                                    android.content.Intent.ACTION_VIEW
                                ).apply {
                                    setDataAndType(uri, "video/*")
                                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                                onDismiss()
                            } catch (_: Exception) {
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("用系统播放器打开")
                    }
                } else {
                    AudioPreviewPlayer(uri = uri)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

/** 删除确认弹窗：可勾选「同时删除源文件」。 */
@Composable
private fun DeleteConfirmDialog(
    count: Int,
    onDismiss: () -> Unit,
    onConfirm: (deleteFile: Boolean) -> Unit,
) {
    var alsoDeleteFile by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (count > 1) "确定要删除这 $count 条记录吗？" else "确定要删除这条记录吗？") },
        text = {
            Column {
                Text("删除记录不会影响文件本身，除非勾选下方选项。")
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { alsoDeleteFile = !alsoDeleteFile },
                ) {
                    Checkbox(checked = alsoDeleteFile, onCheckedChange = { alsoDeleteFile = it })
                    Spacer(Modifier.width(4.dp))
                    Text("同时删除源文件")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(alsoDeleteFile) },
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Text("删除")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}