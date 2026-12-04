package com.asmr.player.ui.asmrone

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.asmr.player.data.remote.asmrone.AsmrOneCloudPlaylist
import com.asmr.player.data.remote.asmrone.AsmrOneCloudWork
import com.asmr.player.data.remote.asmrone.AsmrOnePlaylistFilter
import com.asmr.player.data.remote.asmrone.AsmrOneProgressFilter
import com.asmr.player.ui.common.AsmrAsyncImage
import com.asmr.player.ui.common.EaraLogoLoadingIndicator
import com.asmr.player.ui.common.LocalBottomOverlayPadding
import com.asmr.player.ui.nav.AlbumCoverHintStore
import com.asmr.player.ui.theme.AsmrTheme

@Composable
fun AsmrOneFavoritesEmbeddedPanel(
    tab: AsmrOneFavoritesTab,
    isPageActive: Boolean = true,
    onOpenLogin: () -> Unit,
    onOpenAlbumByRj: (String) -> Unit,
    viewModel: AsmrOneFavoritesViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val colorScheme = AsmrTheme.colorScheme
    val bottomPadding = LocalBottomOverlayPadding.current

    androidx.compose.runtime.LaunchedEffect(tab, isPageActive, uiState.isLoggedIn) {
        if (!isPageActive || !uiState.isLoggedIn) return@LaunchedEffect
        when (tab) {
            AsmrOneFavoritesTab.Reviews -> {
                if (uiState.reviewWorks.isEmpty() && !uiState.isLoadingReviews) {
                    viewModel.loadReviews(reset = true)
                }
            }
            AsmrOneFavoritesTab.Playlists -> {
                if (uiState.playlists.isEmpty() && !uiState.isLoadingPlaylists) {
                    viewModel.loadPlaylists()
                }
            }
        }
    }

    if (!uiState.isLoggedIn) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 24.dp, end = 24.dp, bottom = bottomPadding),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountCircle,
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    tint = colorScheme.primary
                )
                Text(
                    text = "请先登录 asmr.one 账号",
                    style = MaterialTheme.typography.titleMedium,
                    color = colorScheme.textPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "登录后即可在这里直接查看你的 asmr.one 收藏进度与歌单",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.textSecondary
                )
                Button(onClick = onOpenLogin) {
                    Text("去登录 asmr.one")
                }
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "asmr.one：${uiState.username.ifBlank { "已登录" }}",
                style = MaterialTheme.typography.labelMedium,
                color = colorScheme.textSecondary,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            OutlinedButton(
                onClick = onOpenLogin,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                modifier = Modifier.height(30.dp)
            ) {
                Text("账号管理", style = MaterialTheme.typography.labelSmall)
            }
            IconButton(
                onClick = {
                    when (tab) {
                        AsmrOneFavoritesTab.Reviews -> viewModel.loadReviews(reset = true)
                        AsmrOneFavoritesTab.Playlists -> {
                            val active = uiState.activePlaylist
                            if (active != null) viewModel.openPlaylist(active) else viewModel.loadPlaylists()
                        }
                    }
                },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新", modifier = Modifier.size(18.dp))
            }
        }

        when (tab) {
            AsmrOneFavoritesTab.Reviews -> {
                ReviewsTabContent(
                    uiState = uiState,
                    bottomPadding = bottomPadding,
                    onSelectFilter = viewModel::selectProgressFilter,
                    onLoadMore = { viewModel.loadReviews(reset = false) },
                    onRetry = { viewModel.loadReviews(reset = true) },
                    onOpenWork = { work -> openCloudWork(work, onOpenAlbumByRj) }
                )
            }
            AsmrOneFavoritesTab.Playlists -> {
                val activePlaylist = uiState.activePlaylist
                if (activePlaylist != null) {
                    PlaylistDetailContent(
                        playlist = activePlaylist,
                        uiState = uiState,
                        bottomPadding = bottomPadding,
                        onBack = viewModel::closePlaylist,
                        onLoadMore = viewModel::loadMorePlaylistWorks,
                        onRetry = { viewModel.openPlaylist(activePlaylist) },
                        onOpenWork = { work -> openCloudWork(work, onOpenAlbumByRj) }
                    )
                } else {
                    PlaylistsTabContent(
                        uiState = uiState,
                        bottomPadding = bottomPadding,
                        onSelectFilter = viewModel::selectPlaylistFilter,
                        onOpenPlaylist = viewModel::openPlaylist,
                        onRetry = viewModel::loadPlaylists
                    )
                }
            }
        }
    }
}

@Composable
fun AsmrOneFavoritesScreen(
    onOpenLogin: () -> Unit,
    onOpenAlbumByRj: (String) -> Unit,
    viewModel: AsmrOneFavoritesViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val colorScheme = AsmrTheme.colorScheme
    val bottomPadding = LocalBottomOverlayPadding.current

    if (!uiState.isLoggedIn) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountCircle,
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    tint = colorScheme.primary
                )
                Text(
                    text = "请先登录 asmr.one 账号",
                    style = MaterialTheme.typography.titleMedium,
                    color = colorScheme.textPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "登录后即可查看你在 asmr.one 的想听/在听/听过进度与自定义歌单",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.textSecondary
                )
                Button(onClick = onOpenLogin) {
                    Text("去登录 asmr.one")
                }
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "当前账号：${uiState.username.ifBlank { "已登录" }}",
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.textSecondary,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            OutlinedButton(
                onClick = onOpenLogin,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.height(32.dp)
            ) {
                Text("账号管理", style = MaterialTheme.typography.labelMedium)
            }
            IconButton(onClick = { viewModel.refreshCurrentTab() }) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新")
            }
        }

        TabRow(selectedTabIndex = uiState.selectedTab.ordinal) {
            AsmrOneFavoritesTab.entries.forEach { tab ->
                Tab(
                    selected = uiState.selectedTab == tab,
                    onClick = { viewModel.selectTab(tab) },
                    text = { Text(tab.label) }
                )
            }
        }

        when (uiState.selectedTab) {
            AsmrOneFavoritesTab.Reviews -> {
                ReviewsTabContent(
                    uiState = uiState,
                    bottomPadding = bottomPadding,
                    onSelectFilter = viewModel::selectProgressFilter,
                    onLoadMore = { viewModel.loadReviews(reset = false) },
                    onRetry = { viewModel.loadReviews(reset = true) },
                    onOpenWork = { work ->
                        openCloudWork(work, onOpenAlbumByRj)
                    }
                )
            }
            AsmrOneFavoritesTab.Playlists -> {
                val activePlaylist = uiState.activePlaylist
                if (activePlaylist != null) {
                    PlaylistDetailContent(
                        playlist = activePlaylist,
                        uiState = uiState,
                        bottomPadding = bottomPadding,
                        onBack = viewModel::closePlaylist,
                        onLoadMore = viewModel::loadMorePlaylistWorks,
                        onRetry = { viewModel.openPlaylist(activePlaylist) },
                        onOpenWork = { work ->
                            openCloudWork(work, onOpenAlbumByRj)
                        }
                    )
                } else {
                    PlaylistsTabContent(
                        uiState = uiState,
                        bottomPadding = bottomPadding,
                        onSelectFilter = viewModel::selectPlaylistFilter,
                        onOpenPlaylist = viewModel::openPlaylist,
                        onRetry = viewModel::loadPlaylists
                    )
                }
            }
        }
    }
}

private fun openCloudWork(
    work: AsmrOneCloudWork,
    onOpenAlbumByRj: (String) -> Unit
) {
    if (work.rjCode.isBlank()) return
    AlbumCoverHintStore.record(
        albumId = null,
        rjCode = work.rjCode,
        title = work.title,
        circle = work.circle,
        cv = work.cvs.joinToString(", "),
        coverUrl = work.coverUrl
    )
    onOpenAlbumByRj(work.rjCode)
}

@Composable
private fun ReviewsTabContent(
    uiState: AsmrOneFavoritesUiState,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onSelectFilter: (AsmrOneProgressFilter) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onOpenWork: (AsmrOneCloudWork) -> Unit
) {
    val colorScheme = AsmrTheme.colorScheme
    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(AsmrOneProgressFilter.entries, key = { it.name }) { filter ->
                FilterChip(
                    selected = uiState.progressFilter == filter,
                    onClick = { onSelectFilter(filter) },
                    label = { Text(filter.label) }
                )
            }
        }

        if (uiState.reviewTotalCount > 0 && !uiState.isLoadingReviews) {
            Text(
                text = "共 ${uiState.reviewTotalCount} 部作品",
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.textSecondary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
            )
        }

        when {
            uiState.isLoadingReviews -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EaraLogoLoadingIndicator(tint = colorScheme.primary)
                }
            }
            uiState.reviewError.isNotBlank() && uiState.reviewWorks.isEmpty() -> {
                ErrorRetryBlock(message = uiState.reviewError, onRetry = onRetry)
            }
            uiState.reviewWorks.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("该分类下暂无作品", color = colorScheme.textSecondary)
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = 6.dp,
                        bottom = bottomPadding + 20.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(uiState.reviewWorks, key = { "${it.id}:${it.rjCode}" }) { work ->
                        AsmrOneCloudWorkCard(work = work, onClick = { onOpenWork(work) })
                    }
                    if (uiState.reviewHasMore) {
                        item(key = "load-more-reviews") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                OutlinedButton(
                                    onClick = onLoadMore,
                                    enabled = !uiState.isLoadingMoreReviews
                                ) {
                                    Text(if (uiState.isLoadingMoreReviews) "加载中..." else "加载更多")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistsTabContent(
    uiState: AsmrOneFavoritesUiState,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onSelectFilter: (AsmrOnePlaylistFilter) -> Unit,
    onOpenPlaylist: (AsmrOneCloudPlaylist) -> Unit,
    onRetry: () -> Unit
) {
    val colorScheme = AsmrTheme.colorScheme
    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(AsmrOnePlaylistFilter.entries, key = { it.name }) { filter ->
                FilterChip(
                    selected = uiState.playlistFilter == filter,
                    onClick = { onSelectFilter(filter) },
                    label = { Text(filter.label) }
                )
            }
        }

        when {
            uiState.isLoadingPlaylists -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EaraLogoLoadingIndicator(tint = colorScheme.primary)
                }
            }
            uiState.playlistError.isNotBlank() && uiState.playlists.isEmpty() -> {
                ErrorRetryBlock(message = uiState.playlistError, onRetry = onRetry)
            }
            uiState.playlists.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("暂无歌单", color = colorScheme.textSecondary)
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = 6.dp,
                        bottom = bottomPadding + 20.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(uiState.playlists, key = { it.id }) { playlist ->
                        AsmrOnePlaylistCard(
                            playlist = playlist,
                            onClick = { onOpenPlaylist(playlist) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistDetailContent(
    playlist: AsmrOneCloudPlaylist,
    uiState: AsmrOneFavoritesUiState,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onBack: () -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onOpenWork: (AsmrOneCloudWork) -> Unit
) {
    val colorScheme = AsmrTheme.colorScheme
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回歌单列表")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "共 ${uiState.playlistWorkTotalCount} 部作品",
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.textSecondary
                )
            }
        }
        HorizontalDivider(color = colorScheme.textSecondary.copy(alpha = 0.14f))

        when {
            uiState.isLoadingPlaylistWorks -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EaraLogoLoadingIndicator(tint = colorScheme.primary)
                }
            }
            uiState.playlistWorksError.isNotBlank() && uiState.playlistWorks.isEmpty() -> {
                ErrorRetryBlock(message = uiState.playlistWorksError, onRetry = onRetry)
            }
            uiState.playlistWorks.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("歌单内暂无作品", color = colorScheme.textSecondary)
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = 10.dp,
                        bottom = bottomPadding + 20.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(uiState.playlistWorks, key = { "${it.id}:${it.rjCode}" }) { work ->
                        AsmrOneCloudWorkCard(work = work, onClick = { onOpenWork(work) })
                    }
                    if (uiState.playlistWorkHasMore) {
                        item(key = "load-more-playlist-works") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                OutlinedButton(
                                    onClick = onLoadMore,
                                    enabled = !uiState.isLoadingMorePlaylistWorks
                                ) {
                                    Text(if (uiState.isLoadingMorePlaylistWorks) "加载中..." else "加载更多")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AsmrOneCloudWorkCard(
    work: AsmrOneCloudWork,
    onClick: () -> Unit
) {
    val colorScheme = AsmrTheme.colorScheme
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = colorScheme.surfaceVariant.copy(alpha = if (colorScheme.isDark) 0.42f else 0.72f)
        ),
        border = BorderStroke(0.5.dp, colorScheme.textSecondary.copy(alpha = 0.14f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsmrAsyncImage(
                model = work.coverUrl,
                contentDescription = work.title,
                contentScale = ContentScale.Crop,
                placeholderCornerRadius = 8,
                modifier = Modifier
                    .width(92.dp)
                    .height(69.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (work.rjCode.isNotBlank()) {
                        SmallBadge(text = work.rjCode, color = colorScheme.primary)
                    }
                    AsmrOneProgressFilter.fromApiValue(work.progress)?.let { status ->
                        SmallBadge(text = status.label, color = colorScheme.primaryStrong)
                    }
                    if (work.hasSubtitle) {
                        SmallBadge(text = "字幕", color = colorScheme.textSecondary)
                    }
                    work.userRating?.let { stars ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = stars.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.textPrimary
                            )
                        }
                    }
                }
                Text(
                    text = work.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildList {
                    if (work.circle.isNotBlank()) add(work.circle)
                    if (work.cvs.isNotEmpty()) add(work.cvs.joinToString(" / "))
                }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun AsmrOnePlaylistCard(
    playlist: AsmrOneCloudPlaylist,
    onClick: () -> Unit
) {
    val colorScheme = AsmrTheme.colorScheme
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = colorScheme.surfaceVariant.copy(alpha = if (colorScheme.isDark) 0.42f else 0.72f)
        ),
        border = BorderStroke(0.5.dp, colorScheme.textSecondary.copy(alpha = 0.14f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (playlist.coverUrl.isNotBlank()) {
                AsmrAsyncImage(
                    model = playlist.coverUrl,
                    contentDescription = playlist.name,
                    contentScale = ContentScale.Crop,
                    placeholderCornerRadius = 8,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = buildList {
                    add("${playlist.worksCount} 部作品")
                    if (playlist.userName.isNotBlank()) add("创建者：${playlist.userName}")
                }.joinToString(" · ")
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (playlist.description.isNotBlank()) {
                    Text(
                        text = playlist.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SmallBadge(
    text: String,
    color: androidx.compose.ui.graphics.Color
) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = color.copy(alpha = 0.14f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
            maxLines = 1
        )
    }
}

@Composable
private fun ErrorRetryBlock(
    message: String,
    onRetry: () -> Unit
) {
    val colorScheme = AsmrTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = colorScheme.danger
            )
            Button(onClick = onRetry) {
                Text("重试")
            }
        }
    }
}
