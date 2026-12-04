package com.asmr.player.ui.asmrone

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.asmr.player.data.remote.asmrone.AsmrOneAccountClient
import com.asmr.player.data.remote.asmrone.AsmrOneCloudPlaylist
import com.asmr.player.data.remote.asmrone.AsmrOneProgressFilter
import com.asmr.player.data.remote.auth.AsmrOneAuthStore
import com.asmr.player.ui.common.EaraLogoLoadingIndicator
import com.asmr.player.ui.theme.AsmrTheme
import com.asmr.player.util.MessageManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AsmrOneCloudActionUiState(
    val isLoggedIn: Boolean = false,
    val isLoading: Boolean = false,
    val isUpdating: Boolean = false,
    val workId: Int? = null,
    val rjCode: String = "",
    val title: String = "",
    val progress: String? = null,
    val rating: Int? = null,
    val playlists: List<AsmrOneCloudPlaylist> = emptyList(),
    val error: String = ""
)

@HiltViewModel
class AsmrOneCloudActionViewModel @Inject constructor(
    private val accountClient: AsmrOneAccountClient,
    private val authStore: AsmrOneAuthStore,
    private val messageManager: MessageManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(AsmrOneCloudActionUiState(isLoggedIn = authStore.isLoggedIn()))
    val uiState: StateFlow<AsmrOneCloudActionUiState> = _uiState.asStateFlow()
    private var loadJob: Job? = null

    fun loadForWork(rjCode: String, knownWorkId: Int?, title: String) {
        val loggedIn = authStore.isLoggedIn()
        val cleanRj = rjCode.trim().uppercase()
        _uiState.value = AsmrOneCloudActionUiState(
            isLoggedIn = loggedIn,
            isLoading = loggedIn,
            workId = knownWorkId?.takeIf { it > 0 },
            rjCode = cleanRj,
            title = title
        )
        if (!loggedIn) return

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val result = runCatching {
                val resolvedId = knownWorkId?.takeIf { it > 0 }
                    ?: accountClient.resolveWorkIdByRj(cleanRj)
                    ?: throw IllegalStateException("未在 asmr.one 找到作品 $cleanRj")
                coroutineScope {
                    val reviewDeferred = async {
                        runCatching { accountClient.fetchWorkUserReview(resolvedId) }.getOrDefault(null to null)
                    }
                    val playlistsDeferred = async {
                        accountClient.fetchWorkPlaylistStatus(resolvedId)
                    }
                    val (progress, rating) = reviewDeferred.await()
                    val playlistsPage = playlistsDeferred.await()
                    Triple(resolvedId, progress to rating, playlistsPage.playlists)
                }
            }
            result.onSuccess { (resolvedId, reviewPair, playlists) ->
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    workId = resolvedId,
                    progress = reviewPair.first,
                    rating = reviewPair.second,
                    playlists = playlists,
                    error = ""
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = err.message.orEmpty().ifBlank { "加载 asmr.one 云端状态失败" }
                )
            }
        }
    }

    fun setProgress(newProgress: String?) {
        val current = _uiState.value
        val workId = current.workId ?: return
        if (current.isUpdating) return
        viewModelScope.launch {
            _uiState.value = current.copy(isUpdating = true)
            val result = runCatching {
                if (newProgress == null) {
                    accountClient.deleteReview(workId)
                } else {
                    accountClient.updateReview(workId = workId, progress = newProgress, rating = current.rating)
                }
            }
            result.onSuccess {
                val label = AsmrOneProgressFilter.fromApiValue(newProgress)?.label
                _uiState.value = _uiState.value.copy(
                    isUpdating = false,
                    progress = newProgress,
                    rating = if (newProgress == null) null else _uiState.value.rating
                )
                messageManager.showInfo(
                    if (label != null) "已同步 asmr.one 进度：$label" else "已清除 asmr.one 进度"
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(isUpdating = false)
                messageManager.showError(err.message.orEmpty().ifBlank { "更新 asmr.one 进度失败" })
            }
        }
    }

    fun setRating(stars: Int) {
        val current = _uiState.value
        val workId = current.workId ?: return
        if (current.isUpdating || stars !in 1..5) return
        viewModelScope.launch {
            _uiState.value = current.copy(isUpdating = true)
            val targetProgress = current.progress ?: "marked"
            val result = runCatching {
                accountClient.updateReview(workId = workId, progress = targetProgress, rating = stars)
            }
            result.onSuccess {
                _uiState.value = _uiState.value.copy(
                    isUpdating = false,
                    progress = targetProgress,
                    rating = stars
                )
                messageManager.showInfo("已评分 $stars 星并同步到 asmr.one")
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(isUpdating = false)
                messageManager.showError(err.message.orEmpty().ifBlank { "同步评分失败" })
            }
        }
    }

    fun togglePlaylist(playlist: AsmrOneCloudPlaylist) {
        val current = _uiState.value
        val workId = current.workId ?: return
        val add = !playlist.exist
        val updatedPlaylists = current.playlists.map { item ->
            if (item.id == playlist.id) {
                item.copy(
                    exist = add,
                    worksCount = (item.worksCount + if (add) 1 else -1).coerceAtLeast(0)
                )
            } else {
                item
            }
        }
        _uiState.value = current.copy(playlists = updatedPlaylists)

        viewModelScope.launch {
            val result = runCatching {
                accountClient.setWorkInPlaylist(playlistId = playlist.id, workId = workId, add = add)
            }
            result.onSuccess {
                messageManager.showInfo(
                    if (add) "已加入歌单「${playlist.name}」" else "已移出歌单「${playlist.name}」"
                )
            }.onFailure { err ->
                val reverted = _uiState.value.playlists.map { item ->
                    if (item.id == playlist.id) playlist else item
                }
                _uiState.value = _uiState.value.copy(playlists = reverted)
                messageManager.showError(err.message.orEmpty().ifBlank { "歌单操作失败" })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AsmrOneCloudActionDialog(
    rjCode: String,
    knownWorkId: Int?,
    title: String,
    onDismiss: () -> Unit,
    onOpenLogin: () -> Unit,
    viewModel: AsmrOneCloudActionViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val colorScheme = AsmrTheme.colorScheme

    LaunchedEffect(rjCode, knownWorkId) {
        viewModel.loadForWork(rjCode = rjCode, knownWorkId = knownWorkId, title = title)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "asmr.one 云端收藏",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (rjCode.isNotBlank()) {
                    Text(
                        text = rjCode,
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.textSecondary
                    )
                }
            }
        },
        text = {
            when {
                !uiState.isLoggedIn -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "尚未登录 asmr.one 账号。登录后可直接标记想听/在听进度，并将作品加入云端歌单。",
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.textSecondary
                        )
                        Button(
                            onClick = {
                                onDismiss()
                                onOpenLogin()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("去登录 asmr.one")
                        }
                    }
                }
                uiState.isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        EaraLogoLoadingIndicator(tint = colorScheme.primary, size = 28.dp)
                    }
                }
                uiState.error.isNotBlank() -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = uiState.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.danger
                        )
                        TextButton(
                            onClick = { viewModel.loadForWork(rjCode, knownWorkId, title) }
                        ) {
                            Text("重试")
                        }
                    }
                }
                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "收听进度",
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.textSecondary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            val progressOptions = listOf(
                                AsmrOneProgressFilter.MARKED,
                                AsmrOneProgressFilter.LISTENING,
                                AsmrOneProgressFilter.LISTENED,
                                AsmrOneProgressFilter.REPLAY,
                                AsmrOneProgressFilter.POSTPONED
                            )
                            progressOptions.forEach { option ->
                                val selected = uiState.progress == option.apiValue
                                FilterChip(
                                    selected = selected,
                                    enabled = !uiState.isUpdating,
                                    onClick = {
                                        viewModel.setProgress(if (selected) null else option.apiValue)
                                    },
                                    label = { Text(option.label) }
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "评分：",
                                style = MaterialTheme.typography.labelMedium,
                                color = colorScheme.textSecondary
                            )
                            for (star in 1..5) {
                                val filled = (uiState.rating ?: 0) >= star
                                IconButton(
                                    onClick = { viewModel.setRating(star) },
                                    enabled = !uiState.isUpdating,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = if (filled) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                        contentDescription = "$star 星",
                                        tint = if (filled) colorScheme.primary else colorScheme.textSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = colorScheme.textSecondary.copy(alpha = 0.16f))

                        Text(
                            text = "加入我的歌单",
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.textSecondary
                        )
                        if (uiState.playlists.isEmpty()) {
                            Text(
                                text = "暂无可加入的歌单",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.textSecondary
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp)
                            ) {
                                items(uiState.playlists, key = { it.id }) { playlist ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { viewModel.togglePlaylist(playlist) }
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = playlist.exist,
                                            onCheckedChange = { viewModel.togglePlaylist(playlist) }
                                        )
                                        Text(
                                            text = playlist.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colorScheme.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(modifier = Modifier.size(6.dp))
                                        Text(
                                            text = "${playlist.worksCount}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colorScheme.textSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭")
            }
        }
    )
}
