package com.asmr.player.ui.player

import com.asmr.player.i18n.appString
import com.asmr.player.R

import com.asmr.player.ui.common.formatStoredArtist

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.media3.common.MediaItem
import com.asmr.player.ui.common.AsmrAsyncImage
import com.asmr.player.ui.common.NoImageLoadingIndicator
import com.asmr.player.ui.theme.AsmrTheme
import com.asmr.player.util.Formatting
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin

internal const val MiniPlayerProgressScrubberTag = "miniPlayerProgressScrubber"

enum class MiniPlayerDisplayMode {
    CoverOnly,
    Expanded
}

private data class MiniPlayerProgress(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L
)

private fun sameMiniPlayerMediaItem(old: MediaItem?, new: MediaItem?): Boolean {
    if (old === new) return true
    if (old == null || new == null) return false
    return old.mediaId == new.mediaId &&
        old.localConfiguration?.uri == new.localConfiguration?.uri &&
        old.mediaMetadata.artworkUri == new.mediaMetadata.artworkUri &&
        old.mediaMetadata.title?.toString() == new.mediaMetadata.title?.toString() &&
        old.mediaMetadata.artist?.toString() == new.mediaMetadata.artist?.toString()
}

internal fun miniPlayerPlayFeedbackEmphasis(progress: Float): Float {
    val normalizedProgress = progress.coerceIn(0f, 1f)
    return sin(normalizedProgress.toDouble() * PI).toFloat().coerceAtLeast(0f)
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
fun MiniPlayer(
    displayMode: MiniPlayerDisplayMode,
    onDisplayModeChange: (MiniPlayerDisplayMode) -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenQueue: () -> Unit,
    playFeedbackSignal: Long = 0L,
    largeLayout: Boolean = false,
    allowCollapse: Boolean = true,
    compactScale: Float = 1f,
    modifier: Modifier = Modifier,
    viewModel: PlayerViewModel = hiltViewModel()
) {
    val currentItemState by remember(viewModel) {
        viewModel.playback
            .map { it.currentMediaItem }
            .distinctUntilChanged(::sameMiniPlayerMediaItem)
    }.collectAsStateWithLifecycle(initialValue = null)
    val playWhenReady by remember(viewModel) {
        viewModel.playback
            .map { it.playWhenReady }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = false)
    val progressState = remember(viewModel, displayMode) {
        if (displayMode == MiniPlayerDisplayMode.Expanded) {
            viewModel.playback
                .map { MiniPlayerProgress(it.positionMs, it.durationMs) }
                .distinctUntilChanged()
        } else {
            flowOf(MiniPlayerProgress())
        }
    }.collectAsStateWithLifecycle(initialValue = MiniPlayerProgress())
    val resolvedDurationMs by viewModel.resolvedDurationMs.collectAsStateWithLifecycle()
    val isFavorite by viewModel.isFavorite.collectAsStateWithLifecycle()
    val item = currentItemState ?: return
    val metadata = item.mediaMetadata
    val colorScheme = AsmrTheme.colorScheme
    val currentMediaId = item.mediaId
    val resolvedCompactScale = compactScale.coerceIn(0.72f, 1f)
    val barHeight = (if (largeLayout) 78.dp else 70.dp) * resolvedCompactScale
    val topRowHeight = (if (largeLayout) 54.dp else 48.dp) * resolvedCompactScale
    val coverSize = (if (largeLayout) 46.dp else 40.dp) * resolvedCompactScale
    val coverHorizontalInset = (if (largeLayout) 10.dp else 8.dp) * resolvedCompactScale
    val expandedCornerRadius = (if (largeLayout) 22.dp else 18.dp) * resolvedCompactScale
    val miniPlayerBorderColor = if (colorScheme.isDark) {
        Color.White.copy(alpha = 0.14f)
    } else {
        colorScheme.primaryStrong.copy(alpha = 0.14f)
    }
    val playFeedbackProgress = remember { Animatable(1f) }

    LaunchedEffect(playFeedbackSignal) {
        if (playFeedbackSignal > 0L) {
            playFeedbackProgress.snapTo(0f)
            playFeedbackProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 720,
                    easing = FastOutSlowInEasing
                )
            )
        }
    }

    var optimisticIsPlaying by remember { mutableStateOf<Boolean?>(null) }
    var stableMediaId by remember { mutableStateOf(currentMediaId) }
    val isPlayingEffective = optimisticIsPlaying ?: playWhenReady
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(0L) }
    var pendingSeekTargetMs by remember { mutableStateOf<Long?>(null) }

    val effectiveDurationMs = when {
        progressState.value.durationMs > 0L && resolvedDurationMs > 0L ->
            maxOf(progressState.value.durationMs, resolvedDurationMs)
        progressState.value.durationMs > 0L -> progressState.value.durationMs
        else -> resolvedDurationMs
    }
    val playerPositionMs = progressState.value.positionMs.coerceAtLeast(0L)

    LaunchedEffect(currentMediaId) {
        if (currentMediaId != stableMediaId) {
            stableMediaId = currentMediaId
            optimisticIsPlaying = null
            if (isScrubbing) {
                isScrubbing = false
                viewModel.setUserScrubbing(false)
            }
            pendingSeekTargetMs = null
        }
    }

    LaunchedEffect(pendingSeekTargetMs, playerPositionMs) {
        val target = pendingSeekTargetMs ?: return@LaunchedEffect
        if (abs(playerPositionMs - target) <= 1_200L) {
            pendingSeekTargetMs = null
        }
    }

    LaunchedEffect(pendingSeekTargetMs) {
        if (pendingSeekTargetMs != null) {
            delay(650L)
            pendingSeekTargetMs = null
        }
    }

    DisposableEffect(viewModel) {
        onDispose {
            if (isScrubbing) {
                viewModel.setUserScrubbing(false)
            }
        }
    }

    LaunchedEffect(optimisticIsPlaying) {
        if (optimisticIsPlaying != null) {
            delay(1_500)
            optimisticIsPlaying = null
        }
    }

    val displayPositionMs = when {
        isScrubbing -> scrubPositionMs
        pendingSeekTargetMs != null -> pendingSeekTargetMs ?: playerPositionMs
        else -> playerPositionMs
    }.let { raw ->
        if (effectiveDurationMs > 0L) raw.coerceIn(0L, effectiveDurationMs) else raw.coerceAtLeast(0L)
    }

    AnimatedContent(
        targetState = displayMode,
        modifier = modifier,
        transitionSpec = {
            fadeIn(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            ) togetherWith fadeOut(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            ) using SizeTransform(clip = false)
        },
        label = "miniPlayerMode"
    ) { mode ->
        when (mode) {
            MiniPlayerDisplayMode.CoverOnly -> {
                MiniPlayerCoverOnly(
                    artworkModel = metadata.artworkUri,
                    isPlaying = isPlayingEffective,
                    playFeedbackProgress = { playFeedbackProgress.value },
                    onExpand = { onDisplayModeChange(MiniPlayerDisplayMode.Expanded) },
                    largeLayout = largeLayout,
                    compactScale = resolvedCompactScale
                )
            }

            MiniPlayerDisplayMode.Expanded -> {
                BoxWithConstraints {
                    val widthProgress = ((maxWidth.value - 220f) / 280f).coerceIn(0f, 1f)
                    val controlsSpacing =
                        ((if (largeLayout) 4f else 2f) + (if (largeLayout) 6f else 5f) * widthProgress).dp *
                            resolvedCompactScale
                    val controlsButtonSize =
                        ((if (largeLayout) 32f else 28f) + (if (largeLayout) 8f else 6f) * widthProgress).dp *
                            resolvedCompactScale
                    val favoriteIconSize = (if (largeLayout) 19.dp else 17.dp) * resolvedCompactScale
                    val playbackIconSize = (if (largeLayout) 22.dp else 20.dp) * resolvedCompactScale
                    val queueIconSize = (if (largeLayout) 20.dp else 18.dp) * resolvedCompactScale
                    val expandedShape = RoundedCornerShape(expandedCornerRadius)
                    val expandedContainerColor = lerp(
                        colorScheme.surface,
                        colorScheme.primarySoft,
                        if (colorScheme.isDark) 0.05f else 0.08f
                    ).copy(alpha = if (colorScheme.isDark) 0.93f else 0.95f)
                        .compositeOver(colorScheme.background)

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(barHeight)
                            .graphicsLayer {
                                val emphasis = miniPlayerPlayFeedbackEmphasis(playFeedbackProgress.value)
                                val scale = 1f + emphasis * 0.018f
                                scaleX = scale
                                scaleY = scale
                            }
                            .drawWithCache {
                                val feedbackOutline = expandedShape.createOutline(
                                    size = size,
                                    layoutDirection = layoutDirection,
                                    density = this
                                )
                                val feedbackPath = when (feedbackOutline) {
                                    is Outline.Rectangle -> Path().apply { addRect(feedbackOutline.rect) }
                                    is Outline.Rounded -> Path().apply { addRoundRect(feedbackOutline.roundRect) }
                                    is Outline.Generic -> feedbackOutline.path
                                }
                                onDrawWithContent {
                                    val progress = playFeedbackProgress.value.coerceIn(0f, 1f)
                                    val fade = 1f - progress
                                    if (fade > 0f) {
                                        drawPath(
                                            path = feedbackPath,
                                            color = colorScheme.primary.copy(alpha = 0.14f * fade)
                                        )
                                    }
                                    drawContent()
                                    if (fade > 0f) {
                                        drawPath(
                                            path = feedbackPath,
                                            color = colorScheme.primary.copy(alpha = 0.78f * fade),
                                            style = Stroke(width = (2.5.dp + 1.5.dp * fade).toPx())
                                        )
                                    }
                                }
                            }
                    ) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(expandedContainerColor, expandedShape)
                        )
                        Column(modifier = Modifier.fillMaxSize()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(topRowHeight),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(0.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(start = coverHorizontalInset)
                                        .size(coverSize)
                                        .clip(CircleShape)
                                        .background(colorScheme.surfaceVariant)
                                        .clickable {
                                            if (allowCollapse) {
                                                onDisplayModeChange(MiniPlayerDisplayMode.CoverOnly)
                                            } else {
                                                onOpenNowPlaying()
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsmrAsyncImage(
                                        model = metadata.artworkUri,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        placeholderCornerRadius = (46 * resolvedCompactScale).roundToInt(),
                                        loading = NoImageLoadingIndicator,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }

                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .padding(
                                            start = (if (largeLayout) 12.dp else 10.dp) * resolvedCompactScale,
                                            end = 8.dp * resolvedCompactScale
                                        )
                                        .clickable(onClick = onOpenNowPlaying),
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = metadata.title?.toString().orEmpty().ifBlank { appString(R.string.ui_not_played) },
                                        modifier = Modifier
                                            .basicMarquee()
                                            // 走马灯只平移已录制的文字图层，避免逐帧让整张迷你栏和列表
                                            // 重新栅格化；动画参数与原生 basicMarquee 保持完全一致。
                                            .graphicsLayer {
                                                compositingStrategy = CompositingStrategy.ModulateAlpha
                                            },
                                        maxLines = 1,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                        color = colorScheme.textPrimary
                                    )
                                    Text(
                                        text = remember(metadata.artist) { formatStoredArtist(metadata.artist?.toString().orEmpty()) },
                                        modifier = Modifier.graphicsLayer {
                                            compositingStrategy = CompositingStrategy.Offscreen
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.textSecondary
                                    )
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .padding(end = 8.dp * resolvedCompactScale)
                                        .graphicsLayer {
                                            compositingStrategy = CompositingStrategy.Offscreen
                                        },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(controlsSpacing)
                                ) {
                                    IconButton(
                                        onClick = { viewModel.toggleFavorite() },
                                        modifier = Modifier.size(controlsButtonSize)
                                    ) {
                                        Icon(
                                            imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                            contentDescription = null,
                                            tint = if (isFavorite) Color.Red else colorScheme.onSurface.copy(alpha = 0.6f),
                                            modifier = Modifier.size(favoriteIconSize)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            val shouldPlay = nextPlaybackRequest(
                                                optimisticIsPlaying = optimisticIsPlaying,
                                                playWhenReady = playWhenReady
                                            )
                                            optimisticIsPlaying = shouldPlay
                                            if (shouldPlay) viewModel.play() else viewModel.pause()
                                        },
                                        modifier = Modifier.size(controlsButtonSize)
                                    ) {
                                        Icon(
                                            imageVector = if (isPlayingEffective) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = colorScheme.primary,
                                            modifier = Modifier.size(playbackIconSize)
                                        )
                                    }
                                    IconButton(
                                        onClick = onOpenQueue,
                                        modifier = Modifier.size(controlsButtonSize)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                            contentDescription = null,
                                            tint = colorScheme.onSurface,
                                            modifier = Modifier.size(queueIconSize)
                                        )
                                    }
                                }
                            }

                            MiniPlayerProgressScrubber(
                                positionMs = displayPositionMs,
                                durationMs = effectiveDurationMs,
                                isScrubbing = isScrubbing,
                                activeColor = colorScheme.primary,
                                inactiveColor = colorScheme.primary.copy(alpha = 0.16f),
                                timeColor = colorScheme.textSecondary,
                                scrubbingTimeColor = colorScheme.primary,
                                onScrubStart = { targetMs ->
                                    isScrubbing = true
                                    scrubPositionMs = targetMs
                                    pendingSeekTargetMs = null
                                    viewModel.setUserScrubbing(true)
                                },
                                onScrubChange = { targetMs ->
                                    scrubPositionMs = targetMs
                                },
                                onScrubEnd = { targetMs ->
                                    isScrubbing = false
                                    scrubPositionMs = targetMs
                                    pendingSeekTargetMs = targetMs
                                    viewModel.setUserScrubbing(false)
                                    viewModel.seekTo(targetMs)
                                },
                                onScrubCancel = {
                                    isScrubbing = false
                                    viewModel.setUserScrubbing(false)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(
                                        start = (if (largeLayout) 14.dp else 12.dp) * resolvedCompactScale,
                                        end = (if (largeLayout) 14.dp else 12.dp) * resolvedCompactScale,
                                        bottom = 3.dp * resolvedCompactScale
                                    )
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .border(
                                width = 1.dp,
                                color = miniPlayerBorderColor,
                                shape = expandedShape
                            )
                    )
                }
            }
        }
    }
}

@Composable
internal fun MiniPlayerProgressScrubber(
    positionMs: Long,
    durationMs: Long,
    isScrubbing: Boolean,
    activeColor: Color,
    inactiveColor: Color,
    timeColor: Color,
    scrubbingTimeColor: Color,
    onScrubStart: (Long) -> Unit,
    onScrubChange: (Long) -> Unit,
    onScrubEnd: (Long) -> Unit,
    onScrubCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val safeDurationMs = durationMs.coerceAtLeast(0L)
    val safePositionMs = if (safeDurationMs > 0L) positionMs.coerceIn(0L, safeDurationMs) else 0L
    val fraction = if (safeDurationMs > 0L) {
        (safePositionMs.toDouble() / safeDurationMs.toDouble()).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    val canScrub = safeDurationMs > 0L
    val layoutDirection = LocalLayoutDirection.current
    val latestOnScrubStart by rememberUpdatedState(onScrubStart)
    val latestOnScrubChange by rememberUpdatedState(onScrubChange)
    val latestOnScrubEnd by rememberUpdatedState(onScrubEnd)
    val latestOnScrubCancel by rememberUpdatedState(onScrubCancel)

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = Formatting.formatTrackTime(safePositionMs),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = if (isScrubbing) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = if (isScrubbing) scrubbingTimeColor else timeColor,
            maxLines = 1
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .testTag(MiniPlayerProgressScrubberTag)
                .semantics(mergeDescendants = true) {
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = fraction,
                        range = 0f..1f
                    )
                }
                .pointerInput(canScrub, safeDurationMs, layoutDirection) {
                    if (!canScrub) return@pointerInput
                    fun xToTargetMs(xPx: Float): Long {
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        val rawFraction = (xPx / width).coerceIn(0f, 1f)
                        val resolvedFraction = if (layoutDirection == LayoutDirection.Rtl) {
                            1f - rawFraction
                        } else {
                            rawFraction
                        }
                        return (resolvedFraction.toDouble() * safeDurationMs.toDouble())
                            .roundToLong()
                            .coerceIn(0L, safeDurationMs)
                    }

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        var currentTargetMs = xToTargetMs(down.position.x)
                        latestOnScrubStart(currentTargetMs)
                        var committed = false
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null) {
                                    break
                                }
                                if (change.positionChanged()) {
                                    currentTargetMs = xToTargetMs(change.position.x)
                                    latestOnScrubChange(currentTargetMs)
                                    change.consume()
                                }
                                if (!change.pressed) {
                                    currentTargetMs = xToTargetMs(change.position.x)
                                    change.consume()
                                    committed = true
                                    latestOnScrubEnd(currentTargetMs)
                                    break
                                }
                            }
                        } finally {
                            if (!committed) {
                                latestOnScrubCancel()
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val trackHeightPx = (if (isScrubbing) 4.dp else 3.dp).toPx()
                val thumbRadiusPx = (if (isScrubbing) 5.5.dp else 4.dp).toPx()
                val centerY = size.height / 2f
                val trackTop = centerY - trackHeightPx / 2f
                val corner = CornerRadius(trackHeightPx / 2f, trackHeightPx / 2f)

                drawRoundRect(
                    color = inactiveColor,
                    topLeft = Offset(0f, trackTop),
                    size = Size(size.width, trackHeightPx),
                    cornerRadius = corner
                )

                val thumbX = if (layoutDirection == LayoutDirection.Ltr) {
                    (size.width * fraction).coerceIn(thumbRadiusPx, (size.width - thumbRadiusPx).coerceAtLeast(thumbRadiusPx))
                } else {
                    (size.width * (1f - fraction)).coerceIn(thumbRadiusPx, (size.width - thumbRadiusPx).coerceAtLeast(thumbRadiusPx))
                }

                val activeLeft = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width * (1f - fraction)
                val activeWidth = (size.width * fraction).coerceAtLeast(0f)
                if (activeWidth > 0f) {
                    drawRoundRect(
                        color = activeColor,
                        topLeft = Offset(activeLeft, trackTop),
                        size = Size(activeWidth, trackHeightPx),
                        cornerRadius = corner
                    )
                }

                if (canScrub) {
                    if (isScrubbing) {
                        drawCircle(
                            color = activeColor.copy(alpha = 0.22f),
                            radius = thumbRadiusPx + 3.5.dp.toPx(),
                            center = Offset(thumbX, centerY)
                        )
                    }
                    drawCircle(
                        color = activeColor,
                        radius = thumbRadiusPx,
                        center = Offset(thumbX, centerY)
                    )
                }
            }
        }

        Text(
            text = if (safeDurationMs > 0L) Formatting.formatTrackTime(safeDurationMs) else "--:--",
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                lineHeight = 12.sp
            ),
            color = timeColor,
            maxLines = 1
        )
    }
}

@Composable
private fun MiniPlayerCoverOnly(
    artworkModel: Any?,
    isPlaying: Boolean,
    playFeedbackProgress: () -> Float,
    onExpand: () -> Unit,
    largeLayout: Boolean,
    compactScale: Float,
    modifier: Modifier = Modifier
) {
    val colorScheme = AsmrTheme.colorScheme
    val compactMinWidth = (if (largeLayout) 76.dp else 64.dp) * compactScale
    val barHeight = (if (largeLayout) 64.dp else 56.dp) * compactScale
    val coverSize = (if (largeLayout) 60.dp else 52.dp) * compactScale
    val placeholderCornerRadius = ((if (largeLayout) 60 else 52) * compactScale)
        .roundToInt()
        .coerceAtLeast(1)
    val miniPlayerBorderColor = if (colorScheme.isDark) {
        Color.White.copy(alpha = 0.14f)
    } else {
        colorScheme.primaryStrong.copy(alpha = 0.14f)
    }
    Box(
        modifier = modifier
            .widthIn(min = compactMinWidth)
            .height(barHeight),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(coverSize)
                .graphicsLayer {
                    val emphasis = miniPlayerPlayFeedbackEmphasis(playFeedbackProgress())
                    val scale = 1f + emphasis * 0.045f
                    scaleX = scale
                    scaleY = scale
                }
                .drawWithCache {
                    val baseRadius = size.minDimension / 2f
                    val minimumExpansion = 2.dp.toPx()
                    val maximumExpansion = 12.dp.toPx()
                    val baseStrokeWidth = 2.5.dp.toPx()
                    onDrawWithContent {
                        val progress = playFeedbackProgress().coerceIn(0f, 1f)
                        val fade = 1f - progress
                        drawContent()
                        if (fade > 0f) {
                            drawCircle(
                                color = colorScheme.primary.copy(alpha = 0.82f * fade),
                                radius = baseRadius + minimumExpansion + maximumExpansion * progress,
                                style = Stroke(width = baseStrokeWidth + 1.5.dp.toPx() * fade)
                            )
                            drawCircle(
                                color = colorScheme.primary.copy(alpha = 0.72f * fade),
                                radius = baseRadius - 1.dp.toPx(),
                                style = Stroke(width = 2.dp.toPx())
                            )
                        }
                    }
                }
                .clip(CircleShape)
                .background(colorScheme.surface)
                .border(width = 1.dp, color = miniPlayerBorderColor, shape = CircleShape)
                .clickable(onClick = onExpand),
            contentAlignment = Alignment.Center
        ) {
            AsmrAsyncImage(
                model = artworkModel,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                placeholderCornerRadius = placeholderCornerRadius,
                loading = NoImageLoadingIndicator,
                modifier = Modifier.fillMaxSize()
            )
            MiniPlayerActivityBars(
                isPlaying = isPlaying,
                modifier = Modifier.align(Alignment.Center),
                tint = Color.White,
                compactScale = compactScale
            )
        }
    }
}

@Composable
private fun MiniPlayerActivityBars(
    isPlaying: Boolean,
    tint: Color,
    compactScale: Float,
    modifier: Modifier = Modifier
) {
    val animatedHeights = if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "miniPlayerBars")
        arrayOf(0, 60, 120, 180, 240, 300).map { delayMs ->
            transition.animateFloat(
                initialValue = 0.18f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        durationMillis = 520,
                        delayMillis = delayMs,
                        easing = FastOutSlowInEasing
                    ),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "miniPlayerBar$delayMs"
            )
        }
    } else {
        null
    }

    Canvas(
        modifier = modifier.size(
            width = ((2.6f * 6f + 1.8f * 5f) * compactScale).dp,
            height = ((4f + 13.55f) * compactScale).dp
        )
    ) {
        val barWidth = (2.6f * compactScale).dp.toPx()
        val spacing = (1.8f * compactScale).dp.toPx()
        val minimumHeight = (4f * compactScale).dp.toPx()
        for (index in 0 until 6) {
            val maximumHeight =
                ((8.2f + (index % 3) * 1.8f + index * 0.35f) * compactScale).dp.toPx()
            val fraction = animatedHeights?.get(index)?.value ?: 0f
            val barHeight = minimumHeight + fraction * maximumHeight
            val left = index * (barWidth + spacing)
            val top = (size.height - barHeight) / 2f
            drawRoundRect(
                color = tint,
                topLeft = androidx.compose.ui.geometry.Offset(left, top),
                size = androidx.compose.ui.geometry.Size(barWidth, barHeight),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}
