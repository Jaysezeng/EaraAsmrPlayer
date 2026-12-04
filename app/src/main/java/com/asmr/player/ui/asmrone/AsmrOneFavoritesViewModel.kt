package com.asmr.player.ui.asmrone

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.asmr.player.data.remote.asmrone.AsmrOneAccountClient
import com.asmr.player.data.remote.asmrone.AsmrOneCloudPlaylist
import com.asmr.player.data.remote.asmrone.AsmrOneCloudWork
import com.asmr.player.data.remote.asmrone.AsmrOnePlaylistFilter
import com.asmr.player.data.remote.asmrone.AsmrOneProgressFilter
import com.asmr.player.data.remote.auth.AsmrOneAuthStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class AsmrOneFavoritesTab(val label: String) {
    Reviews("我的收藏"),
    Playlists("我的歌单")
}

data class AsmrOneFavoritesUiState(
    val isLoggedIn: Boolean = false,
    val username: String = "",
    val selectedTab: AsmrOneFavoritesTab = AsmrOneFavoritesTab.Reviews,
    // Reviews / Progress state
    val progressFilter: AsmrOneProgressFilter = AsmrOneProgressFilter.ALL,
    val reviewWorks: List<AsmrOneCloudWork> = emptyList(),
    val reviewPage: Int = 1,
    val reviewTotalCount: Int = 0,
    val reviewHasMore: Boolean = false,
    val isLoadingReviews: Boolean = false,
    val isLoadingMoreReviews: Boolean = false,
    val reviewError: String = "",
    // Playlists state
    val playlistFilter: AsmrOnePlaylistFilter = AsmrOnePlaylistFilter.ALL,
    val playlists: List<AsmrOneCloudPlaylist> = emptyList(),
    val isLoadingPlaylists: Boolean = false,
    val playlistError: String = "",
    // Opened playlist detail state
    val activePlaylist: AsmrOneCloudPlaylist? = null,
    val playlistWorks: List<AsmrOneCloudWork> = emptyList(),
    val playlistWorkPage: Int = 1,
    val playlistWorkTotalCount: Int = 0,
    val playlistWorkHasMore: Boolean = false,
    val isLoadingPlaylistWorks: Boolean = false,
    val isLoadingMorePlaylistWorks: Boolean = false,
    val playlistWorksError: String = ""
)

@HiltViewModel
class AsmrOneFavoritesViewModel @Inject constructor(
    private val accountClient: AsmrOneAccountClient,
    private val authStore: AsmrOneAuthStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AsmrOneFavoritesUiState(
            isLoggedIn = authStore.isLoggedIn(),
            username = authStore.getUsername()
        )
    )
    val uiState: StateFlow<AsmrOneFavoritesUiState> = _uiState.asStateFlow()

    private var reviewJob: Job? = null
    private var playlistsJob: Job? = null
    private var playlistWorksJob: Job? = null

    init {
        viewModelScope.launch {
            authStore.authState.collect { auth ->
                val wasLoggedIn = _uiState.value.isLoggedIn
                _uiState.value = _uiState.value.copy(
                    isLoggedIn = auth.isLoggedIn,
                    username = auth.username
                )
                if (auth.isLoggedIn && !wasLoggedIn) {
                    refreshCurrentTab()
                } else if (!auth.isLoggedIn) {
                    _uiState.value = AsmrOneFavoritesUiState(
                        isLoggedIn = false,
                        username = "",
                        selectedTab = _uiState.value.selectedTab
                    )
                }
            }
        }
        if (authStore.isLoggedIn()) {
            loadReviews(reset = true)
        }
    }

    fun selectTab(tab: AsmrOneFavoritesTab) {
        if (_uiState.value.selectedTab == tab) return
        _uiState.value = _uiState.value.copy(selectedTab = tab)
        if (!_uiState.value.isLoggedIn) return
        when (tab) {
            AsmrOneFavoritesTab.Reviews -> {
                if (_uiState.value.reviewWorks.isEmpty() && !_uiState.value.isLoadingReviews) {
                    loadReviews(reset = true)
                }
            }
            AsmrOneFavoritesTab.Playlists -> {
                if (_uiState.value.playlists.isEmpty() && !_uiState.value.isLoadingPlaylists) {
                    loadPlaylists()
                }
            }
        }
    }

    fun refreshCurrentTab() {
        if (!_uiState.value.isLoggedIn) return
        when (_uiState.value.selectedTab) {
            AsmrOneFavoritesTab.Reviews -> loadReviews(reset = true)
            AsmrOneFavoritesTab.Playlists -> {
                val active = _uiState.value.activePlaylist
                if (active != null) {
                    loadPlaylistWorks(active, reset = true)
                } else {
                    loadPlaylists()
                }
            }
        }
    }

    fun selectProgressFilter(filter: AsmrOneProgressFilter) {
        if (_uiState.value.progressFilter == filter && _uiState.value.reviewWorks.isNotEmpty()) return
        _uiState.value = _uiState.value.copy(progressFilter = filter)
        loadReviews(reset = true)
    }

    fun loadReviews(reset: Boolean) {
        if (!_uiState.value.isLoggedIn) return
        val current = _uiState.value
        if (!reset && (current.isLoadingReviews || current.isLoadingMoreReviews || !current.reviewHasMore)) {
            return
        }
        val targetPage = if (reset) 1 else current.reviewPage + 1
        reviewJob?.cancel()
        reviewJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoadingReviews = reset,
                isLoadingMoreReviews = !reset,
                reviewError = ""
            )
            val result = runCatching {
                accountClient.fetchReviews(
                    filter = _uiState.value.progressFilter,
                    page = targetPage
                )
            }
            result.onSuccess { page ->
                val merged = if (reset) {
                    page.works
                } else {
                    (_uiState.value.reviewWorks + page.works).distinctBy { it.id }
                }
                _uiState.value = _uiState.value.copy(
                    reviewWorks = merged,
                    reviewPage = page.pagination.currentPage,
                    reviewTotalCount = page.pagination.totalCount,
                    reviewHasMore = page.pagination.hasMore,
                    isLoadingReviews = false,
                    isLoadingMoreReviews = false,
                    reviewError = ""
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    isLoadingReviews = false,
                    isLoadingMoreReviews = false,
                    reviewError = err.message.orEmpty().ifBlank { "加载收藏失败" }
                )
            }
        }
    }

    fun selectPlaylistFilter(filter: AsmrOnePlaylistFilter) {
        if (_uiState.value.playlistFilter == filter && _uiState.value.playlists.isNotEmpty()) return
        _uiState.value = _uiState.value.copy(playlistFilter = filter)
        loadPlaylists()
    }

    fun loadPlaylists() {
        if (!_uiState.value.isLoggedIn) return
        playlistsJob?.cancel()
        playlistsJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoadingPlaylists = true,
                playlistError = ""
            )
            val result = runCatching {
                accountClient.fetchPlaylists(filterBy = _uiState.value.playlistFilter)
            }
            result.onSuccess { page ->
                _uiState.value = _uiState.value.copy(
                    playlists = page.playlists,
                    isLoadingPlaylists = false,
                    playlistError = ""
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    isLoadingPlaylists = false,
                    playlistError = err.message.orEmpty().ifBlank { "加载歌单失败" }
                )
            }
        }
    }

    fun openPlaylist(playlist: AsmrOneCloudPlaylist) {
        _uiState.value = _uiState.value.copy(
            activePlaylist = playlist,
            playlistWorks = emptyList(),
            playlistWorkPage = 1,
            playlistWorkTotalCount = playlist.worksCount,
            playlistWorkHasMore = false,
            playlistWorksError = ""
        )
        loadPlaylistWorks(playlist, reset = true)
    }

    fun closePlaylist() {
        playlistWorksJob?.cancel()
        _uiState.value = _uiState.value.copy(
            activePlaylist = null,
            playlistWorks = emptyList(),
            playlistWorksError = "",
            isLoadingPlaylistWorks = false,
            isLoadingMorePlaylistWorks = false
        )
    }

    fun loadMorePlaylistWorks() {
        val active = _uiState.value.activePlaylist ?: return
        loadPlaylistWorks(active, reset = false)
    }

    private fun loadPlaylistWorks(playlist: AsmrOneCloudPlaylist, reset: Boolean) {
        val current = _uiState.value
        if (!reset && (current.isLoadingPlaylistWorks || current.isLoadingMorePlaylistWorks || !current.playlistWorkHasMore)) {
            return
        }
        val targetPage = if (reset) 1 else current.playlistWorkPage + 1
        playlistWorksJob?.cancel()
        playlistWorksJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoadingPlaylistWorks = reset,
                isLoadingMorePlaylistWorks = !reset,
                playlistWorksError = ""
            )
            val result = runCatching {
                accountClient.fetchPlaylistWorks(playlistId = playlist.id, page = targetPage)
            }
            result.onSuccess { page ->
                val merged = if (reset) {
                    page.works
                } else {
                    (_uiState.value.playlistWorks + page.works).distinctBy { it.id }
                }
                _uiState.value = _uiState.value.copy(
                    playlistWorks = merged,
                    playlistWorkPage = page.pagination.currentPage,
                    playlistWorkTotalCount = page.pagination.totalCount,
                    playlistWorkHasMore = page.pagination.hasMore,
                    isLoadingPlaylistWorks = false,
                    isLoadingMorePlaylistWorks = false,
                    playlistWorksError = ""
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    isLoadingPlaylistWorks = false,
                    isLoadingMorePlaylistWorks = false,
                    playlistWorksError = err.message.orEmpty().ifBlank { "加载歌单作品失败" }
                )
            }
        }
    }
}
