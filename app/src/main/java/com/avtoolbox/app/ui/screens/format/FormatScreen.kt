package com.avtoolbox.app.ui.screens.format

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.avtoolbox.app.media.MediaItem
import com.avtoolbox.app.media.MediaLibrary
import com.avtoolbox.app.ui.components.AudioPreviewPlayer
import com.avtoolbox.app.ui.components.FormatExplainCard
import com.avtoolbox.app.ui.components.ImportPickerDialog
import com.avtoolbox.app.ui.components.SourceFileInfoCard
import com.avtoolbox.app.util.FileUtil
import com.avtoolbox.app.util.formatDuration
import com.avtoolbox.app.util.formatSize
import com.avtoolbox.app.util.formatSize

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FormatScreen(onBack: () -> Unit) {
    val vm: FormatViewModel = viewModel()
    val state by vm.uiState.collectAsState()
    val context = LocalContext.current

    var showImportDialog by remember { mutableStateOf(false) }
    var showLibraryDialog by remember { mutableStateOf(false) }
    var libraryItems by remember { mutableStateOf<List<MediaItem>>(emptyList()) }

    // 系统文件选择器（对应需求里的系统文件管理界面）
    val systemPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { u ->
            try {
                context.contentResolver.takePersistableUriPermission(
                    u,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            } catch (_: Exception) {
                // 某些来源不支持持久化授权，忽略即可
            }
            val name = FileUtil.queryDisplayName(context.contentResolver, u)
            val size = FileUtil.querySize(context.contentResolver, u)
            vm.onFileImported(u, name, size, 0L)
        }
    }

    // 运行时权限：Android 13+ 需要 READ_MEDIA_AUDIO 才能查询媒体库
    val audioPermission = if (Build.VERSION.SDK_INT >= 33) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            libraryItems = MediaLibrary.queryAudio(context)
            showLibraryDialog = true
        }
    }

    fun openLibrary() {
        if (ContextCompat.checkSelfPermission(context, audioPermission) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            libraryItems = MediaLibrary.queryAudio(context)
            showLibraryDialog = true
        } else {
            audioPermissionLauncher.launch(audioPermission)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("音频格式转换") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (state.sourceUri == null) {
                OutlinedButton(
                    onClick = { showImportDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("选择音频文件")
                }
            } else {
                SourceFileInfoCard(
                    fileName = state.sourceName,
                    sizeBytes = state.sourceSize,
                    durationMs = state.sourceDurationMs,
                    format = state.sourceFormat,
                )

                AudioPreviewPlayer(uri = state.sourceUri!!)

                Text(
                    text = "目标格式",
                    style = MaterialTheme.typography.titleSmall,
                )
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("mp3", "m4a", "wav", "flac", "ogg", "aac").forEach { fmt ->
                        FilterChip(
                            selected = state.targetFormat == fmt,
                            onClick = { vm.selectTargetFormat(fmt) },
                            label = { Text(fmt.uppercase()) },
                        )
                    }
                }

                // 格式说明（帮助用户理解格式与数值的含义）
                com.avtoolbox.app.ui.components.FormatExplainCard(
                    format = state.targetFormat,
                )

                // 预计体积
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    ),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "预计输出体积：${formatSize(state.estimatedSize)}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "原文件 ${formatSize(state.sourceSize)}，按目标码率与时长估算，实际以转换结果为准",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // 转换进度
                if (state.isConverting) {
                    Column {
                        LinearProgressIndicator(
                            progress = { state.progress / 100f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "转换中 ${state.progress}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Button(
                    onClick = { vm.convert() },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isConverting,
                ) {
                    Text(if (state.isConverting) "转换中…" else "开始转换")
                }

                state.resultMessage?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }

    if (showImportDialog) {
        ImportPickerDialog(
            title = "选择音频文件",
            mediaKindLabel = "音频",
            onPickSystem = {
                showImportDialog = false
                systemPicker.launch(arrayOf("audio/*"))
            },
            onPickLibrary = {
                showImportDialog = false
                openLibrary()
            },
            onDismiss = { showImportDialog = false },
        )
    }

    if (showLibraryDialog) {
        AlertDialog(
            onDismissRequest = { showLibraryDialog = false },
            title = { Text("选择音频") },
            text = {
                if (libraryItems.isEmpty()) {
                    Text("未找到音频文件，请使用系统文件选择器。")
                } else {
                    LazyColumn {
                        items(libraryItems.size) { i ->
                            val item = libraryItems[i]
                            ListItem(
                                headlineContent = { Text(item.name) },
                                supportingContent = {
                                    Text(
                                        formatSize(item.sizeBytes) +
                                            " · " +
                                            formatDuration(item.durationMs)
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        vm.onFileImported(item)
                                        showLibraryDialog = false
                                    },
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showLibraryDialog = false }) { Text("取消") }
            },
        )
    }
}
