package com.avtoolbox.app.ui.screens.works

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.avtoolbox.app.AVToolboxApp
import com.avtoolbox.app.data.WorkEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class WorksViewModel : ViewModel() {

    private val dao = AVToolboxApp.instance.database.workDao()

    val works = dao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** 批量选择模式下已勾选的记录 id。 */
    private val _selectedIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedIds: StateFlow<Set<Long>> = _selectedIds.asStateFlow()

    /** 是否处于批量选择模式。 */
    private val _selectionMode = MutableStateFlow(false)
    val selectionMode: StateFlow<Boolean> = _selectionMode.asStateFlow()

    fun toggleSelection(id: Long) {
        _selectedIds.update { if (id in it) it - id else it + id }
    }

    fun clearSelection() {
        _selectedIds.value = emptySet()
        _selectionMode.value = false
    }

    fun setSelectionMode(enabled: Boolean) {
        _selectionMode.value = enabled
        if (!enabled) _selectedIds.value = emptySet()
    }

    fun selectAll() {
        _selectedIds.value = works.value.map { it.id }.toSet()
    }

    /**
     * 取得作品对应的 Uri（非阻塞）。
     *
     * 新记录直接存了 uri；老版本记录（数据库 v1）没有该字段，
     * 这时按文件名到 MediaStore 里反查一次，保证仍可播放 / 删除。
     * 解析结果会缓存，并异步回填数据库。
     */
    private val uriCache = mutableMapOf<Long, Uri>()

    fun resolveUri(work: WorkEntity): Uri? {
        uriCache[work.id]?.let { return it }
        work.uri?.let {
            val parsed = Uri.parse(it)
            uriCache[work.id] = parsed
            return parsed
        }
        // 同步反查（MediaStore 查询很快），查不到就返回 null
        val found = runCatching {
            com.avtoolbox.app.media.MediaLibrary.findUriByName(
                AVToolboxApp.instance, work.fileName, work.kind
            )
        }.getOrNull()
        if (found != null) {
            uriCache[work.id] = found
            viewModelScope.launch { dao.updateUri(work.id, found.toString()) }
        }
        return found
    }

    /**
     * 删除记录；deleteFile = true 时同时删除 MediaStore 中的成品文件。
     * @return 实际删除的文件数量（用于提示）
     */
    fun delete(works: List<WorkEntity>, deleteFile: Boolean, onDone: (Int) -> Unit = {}) {
        if (works.isEmpty()) return
        viewModelScope.launch {
            var removed = 0
            for (work in works) {
                if (deleteFile) {
                    val uri = work.uri?.let { Uri.parse(it) }
                        ?: com.avtoolbox.app.media.MediaLibrary.findUriByName(
                            AVToolboxApp.instance, work.fileName, work.kind
                        )
                    uri?.let { u ->
                        try {
                            removed += AVToolboxApp.instance.contentResolver.delete(u, null, null)
                        } catch (_: Exception) {
                        }
                    }
                }
                dao.deleteById(work.id)
            }
            clearSelection()
            onDone(removed)
        }
    }
}

/** MutableStateFlow 的 update 扩展。 */
private inline fun <T> MutableStateFlow<T>.update(transform: (T) -> T) {
    value = transform(value)
}
