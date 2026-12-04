package com.asmr.player.ui.playlists

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.asmr.player.data.local.db.entities.PlaylistItemEntity
import com.asmr.player.data.repository.PlaylistRepository
import com.asmr.player.playback.PlaybackSnapshot
import com.asmr.player.ui.asmrone.AsmrOneFavoritesEmbeddedPanel
import com.asmr.player.ui.asmrone.AsmrOneFavoritesTab
import com.asmr.player.ui.asmrone.AsmrOneFavoritesViewModel
import com.asmr.player.ui.common.EaraLogoLoadingIndicator
import com.asmr.player.ui.common.LocalMainHeaderPadding
import com.asmr.player.ui.common.collectAsStateWhileActive
import com.asmr.player.ui.theme.AsmrTheme
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

object FavoritesPageTabs {
    const val LOCAL = 0
    const val ASMR_ONE_REVIEWS = 1
    const val ASMR_ONE_PLAYLISTS = 2
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SystemPlaylistScreen(
    windowSizeClass: WindowSizeClass,
    isActive: Boolean = true,
    isDataActive: Boolean = isActive,
    onPlayAll: (List<PlaylistItemEntity>, PlaylistItemEntity) -> Unit,
    onResumeAll: (List<PlaylistItemEntity>, PlaylistItemEntity, Long) -> Unit,
    playback: StateFlow<PlaybackSnapshot>,
    scrollToTopSignal: Long = 0L,
    requestedTab: Int? = null,
    requestedTabSignal: Long = 0L,
    onOpenAsmrOneLogin: () -> Unit = {},
    onOpenAlbumByRj: (String) -> Unit = {},
    onDrawerGestureLockChanged: (Boolean) -> Unit = {},
    viewModel: PlaylistsViewModel = hiltViewModel(),
    playlistDetailViewModel: PlaylistDetailViewModel = hiltViewModel(),
    asmrOneFavoritesViewModel: AsmrOneFavoritesViewModel = hiltViewModel()
) {
    val playlists by viewModel.playlists.collectAsStateWhileActive(isDataActive)
    val targetName = PlaylistRepository.PLAYLIST_FAVORITES
    val playlist = playlists.firstOrNull { it.name == targetName }
    val colorScheme = AsmrTheme.colorScheme
    val scope = rememberCoroutineScope()

    val tabs = listOf("本地收藏", "asmr.one 收藏", "asmr.one 歌单")
    val pagerState = rememberPagerState(
        initialPage = FavoritesPageTabs.LOCAL,
        pageCount = { tabs.size }
    )

    LaunchedEffect(requestedTabSignal) {
        if (requestedTabSignal > 0L && requestedTab != null) {
            val target = requestedTab.coerceIn(0, tabs.lastIndex)
            if (pagerState.currentPage != target) {
                pagerState.scrollToPage(target)
            }
        }
    }

    // 在第 2/3 个 Tab 或正在左右滑动切换 Tab 时锁定外层侧边栏手势，
    // 确保左右滑动优先切换「本地收藏 / asmr.one 收藏 / asmr.one 歌单」，只有已在最左侧且静止时右滑才呼出侧边栏。
    val shouldLockDrawerGesture = isActive && (pagerState.currentPage > 0 || pagerState.isScrollInProgress)
    LaunchedEffect(shouldLockDrawerGesture) {
        onDrawerGestureLockChanged(shouldLockDrawerGesture)
    }
    DisposableEffect(Unit) {
        onDispose { onDrawerGestureLockChanged(false) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = LocalMainHeaderPadding.current)
    ) {
        TabRow(
            selectedTabIndex = pagerState.currentPage,
            containerColor = Color.Transparent,
            contentColor = colorScheme.primaryStrong,
            modifier = Modifier.fillMaxWidth()
        ) {
            tabs.forEachIndexed { index, title ->
                val isSelected = pagerState.currentPage == index
                Tab(
                    selected = isSelected,
                    onClick = {
                        if (pagerState.currentPage != index) {
                            scope.launch { pagerState.animateScrollToPage(index) }
                        }
                    },
                    text = {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }

        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { page ->
            CompositionLocalProvider(LocalMainHeaderPadding provides 0.dp) {
                when (page) {
                    FavoritesPageTabs.LOCAL -> {
                        if (playlist == null) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                EaraLogoLoadingIndicator(tint = colorScheme.primary)
                            }
                        } else {
                            PlaylistDetailScreen(
                                windowSizeClass = windowSizeClass,
                                isActive = isActive && pagerState.currentPage == FavoritesPageTabs.LOCAL,
                                isDataActive = isDataActive,
                                playlistId = playlist.id,
                                title = playlist.name,
                                onPlayAll = onPlayAll,
                                onResumeAll = onResumeAll,
                                playback = playback,
                                scrollToTopSignal = scrollToTopSignal,
                                viewModel = playlistDetailViewModel,
                            )
                        }
                    }
                    FavoritesPageTabs.ASMR_ONE_REVIEWS -> {
                        AsmrOneFavoritesEmbeddedPanel(
                            tab = AsmrOneFavoritesTab.Reviews,
                            isPageActive = isActive && pagerState.currentPage == FavoritesPageTabs.ASMR_ONE_REVIEWS,
                            onOpenLogin = onOpenAsmrOneLogin,
                            onOpenAlbumByRj = onOpenAlbumByRj,
                            viewModel = asmrOneFavoritesViewModel
                        )
                    }
                    else -> {
                        AsmrOneFavoritesEmbeddedPanel(
                            tab = AsmrOneFavoritesTab.Playlists,
                            isPageActive = isActive && pagerState.currentPage == FavoritesPageTabs.ASMR_ONE_PLAYLISTS,
                            onOpenLogin = onOpenAsmrOneLogin,
                            onOpenAlbumByRj = onOpenAlbumByRj,
                            viewModel = asmrOneFavoritesViewModel
                        )
                    }
                }
            }
        }
    }
}
