package com.openapi.feature.chat.roles.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.openapi.feature.chat.roles.data.RolesDependencies
import com.openapi.feature.chat.roles.domain.CardImport
import com.openapi.feature.chat.roles.domain.RoleDivision
import com.openapi.feature.chat.roles.domain.RoleSummary
import com.openapi.feature.chat.roles.domain.SillyTavernCardImporter
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 列表筛选：精选、全部、收藏、最近，或某个分类。收藏和最近只读本地，不走网络。 */
sealed interface RoleFilter {
    data object Featured : RoleFilter
    data object All : RoleFilter
    data object Favorites : RoleFilter
    data object Recent : RoleFilter
    data class Division(val id: String) : RoleFilter
}

data class RolePickerState(
    val divisions: List<RoleDivision> = emptyList(),
    val filter: RoleFilter = RoleFilter.Featured,
    val query: String = "",
    val items: List<RoleSummary> = emptyList(),
    val total: Int = 0,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    /** 最近一次请求失败（网络或服务端），界面据此显示重试，而不是显示"没有结果"。 */
    val failed: Boolean = false,
    /** 已收藏的角色 id，列表里用来画星标。 */
    val favoriteIds: Set<String> = emptySet(),
    /** 已解析、等待用户确认的导入预览（null = 没有预览）。 */
    val importPreview: CardImport.Success? = null,
    /** 正在建角色：按钮转圈并禁用重复提交。 */
    val importing: Boolean = false,
    /** 导入的失败原因（解析失败 / 建角色失败），界面显示一句人话。 */
    val importError: String? = null,
    /** 刚导入成功的角色名；非空时显示一条提示，用户关掉或继续操作后清空。 */
    val importedName: String? = null,
) {
    val hasMore: Boolean get() = items.size < total
    val isLocalFilter: Boolean get() = filter == RoleFilter.Favorites || filter == RoleFilter.Recent
}

class RolePickerViewModel : ViewModel() {

    private val repository = RolesDependencies.require()

    private val _state = MutableStateFlow(
        RolePickerState(favoriteIds = repository.favorites().mapTo(HashSet()) { it.id }),
    )
    val state: StateFlow<RolePickerState> = _state.asStateFlow()

    private var loadJob: Job? = null

    init {
        reload()
        viewModelScope.launch {
            val divisions = repository.divisions()
            if (divisions != null) _state.update { it.copy(divisions = divisions) }
        }
    }

    fun onFilterChange(filter: RoleFilter) {
        if (filter == _state.value.filter) return
        _state.update { it.copy(filter = filter) }
        reload()
    }

    /** 输入停顿 300ms 后再请求，避免每敲一个字都打一次服务端。 */
    fun onQueryChange(query: String) {
        _state.update { it.copy(query = query) }
        reload(debounceMs = 300)
    }

    /** 用户选中了某个角色（即将开始对话），记入最近使用。 */
    fun onRolePicked(role: RoleSummary) {
        repository.recordUse(role)
    }

    fun retry() = reload()

    /**
     * 用户挑了一个角色卡文件，这里只做解析，不建角色——先给用户看一眼「我读到了什么、
     * 我改了什么」（[RolePickerState.importPreview]），确认后才写服务端。
     */
    fun onCardBytes(bytes: ByteArray) {
        handle(SillyTavernCardImporter.importFile(bytes))
    }

    /** 纯文本入口（测试与粘贴场景）。 */
    fun onCardText(text: String) {
        handle(SillyTavernCardImporter.import(text))
    }

    private fun handle(result: CardImport) {
        when (result) {
            is CardImport.Failure ->
                _state.update { it.copy(importPreview = null, importError = result.reason) }
            is CardImport.Success ->
                _state.update { it.copy(importPreview = result, importError = null, importedName = null) }
        }
    }

    /** 读文件失败（编码、权限、文件被删）也要有出口，不能静默。 */
    fun onCardReadFailed() {
        _state.update { it.copy(importPreview = null, importError = "读不到这个文件，换一份试试") }
    }

    fun dismissImport() {
        _state.update { it.copy(importPreview = null, importError = null) }
    }

    /** 确认导入：建角色，成功后切到「全部」并刷新——自建角色没有分类，精选里看不到它。 */
    fun confirmImport() {
        val preview = _state.value.importPreview ?: return
        if (_state.value.importing) return
        viewModelScope.launch {
            _state.update { it.copy(importing = true) }
            val created = repository.createRole(preview.name, preview.description, preview.prompt)
            if (created == null) {
                _state.update { it.copy(importing = false, importError = "导入失败：检查网络或登录状态") }
                return@launch
            }
            _state.update {
                it.copy(
                    importing = false,
                    importPreview = null,
                    importError = null,
                    importedName = created.name,
                    filter = RoleFilter.All,
                )
            }
            reload()
        }
    }

    /** 关掉「已导入」提示。 */
    fun dismissImportedNotice() {
        _state.update { it.copy(importedName = null) }
    }

    /** 切换收藏。在"收藏"列表里取消收藏会直接让该行消失。 */
    fun onToggleFavorite(role: RoleSummary) {
        repository.toggleFavorite(role)
        val ids = repository.favorites().mapTo(HashSet()) { it.id }
        _state.update { it.copy(favoriteIds = ids) }
        if (_state.value.filter == RoleFilter.Favorites) reload()
    }

    fun loadMore() {
        val s = _state.value
        if (s.isLocalFilter || s.loading || s.loadingMore || !s.hasMore || s.failed) return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loadingMore = true) }
            val page = fetch(s, offset = s.items.size)
            _state.update {
                if (page == null) {
                    it.copy(loadingMore = false, failed = true)
                } else {
                    // 以 id 去重：翻页期间服务端内容变动时，不让同一个角色出现两次
                    val known = it.items.mapTo(HashSet()) { r -> r.id }
                    it.copy(
                        items = it.items + page.items.filter { r -> r.id !in known },
                        total = page.total,
                        loadingMore = false,
                    )
                }
            }
        }
    }

    private fun reload(debounceMs: Long = 0) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (debounceMs > 0) delay(debounceMs)
            val s = _state.value
            if (s.isLocalFilter) {
                val source = if (s.filter == RoleFilter.Favorites) repository.favorites() else repository.recents()
                val matched = source.filter { matches(it, s.query) }
                _state.update {
                    it.copy(loading = false, loadingMore = false, failed = false, items = matched, total = matched.size)
                }
                return@launch
            }
            _state.update { it.copy(loading = true, loadingMore = false, failed = false) }
            val page = fetch(_state.value, offset = 0)
            _state.update {
                if (page == null) {
                    it.copy(loading = false, failed = true, items = emptyList(), total = 0)
                } else {
                    it.copy(loading = false, items = page.items, total = page.total)
                }
            }
        }
    }

    private fun matches(role: RoleSummary, query: String): Boolean {
        if (query.isBlank()) return true
        val q = query.trim()
        return role.name.contains(q, ignoreCase = true) || role.description.contains(q, ignoreCase = true)
    }

    private suspend fun fetch(s: RolePickerState, offset: Int) = repository.roles(
        division = (s.filter as? RoleFilter.Division)?.id,
        query = s.query,
        featuredOnly = s.filter == RoleFilter.Featured && s.query.isBlank(),
        limit = PAGE_SIZE,
        offset = offset,
    )

    private companion object {
        const val PAGE_SIZE = 30
    }
}
