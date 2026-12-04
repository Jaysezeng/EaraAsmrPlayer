package com.asmr.player.ui.nav

import com.asmr.player.R
import com.asmr.player.i18n.appString
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asmr.player.ui.common.consumeTapThrough
import com.asmr.player.ui.player.MiniPlayer
import com.asmr.player.ui.player.MiniPlayerDisplayMode
import com.asmr.player.ui.theme.AsmrTheme

const val BottomNavBarTag = "bottomChromeNavBar"
const val BottomNavOverflowTag = "bottomChromeOverflow"
const val BottomChromeMiniPlayerTag = "bottomChromeMiniPlayer"

private val BottomNavBarHeightCompact = 64.dp
private val BottomNavBarHeightLarge = 70.dp
private val BottomChromeOverlayHeightCompactNoMini = 84.dp
private val BottomChromeOverlayHeightLargeNoMini = 92.dp
private val BottomChromeOverlayHeightCompactWithMini = 152.dp
private val BottomChromeOverlayHeightLargeWithMini = 168.dp
internal val BottomChromeMaxGroupWidthCompact = 560.dp
internal val BottomChromeMaxGroupWidthLarge = 680.dp

internal fun bottomChromeWidthLimit(availableWidth: Dp, largeLayout: Boolean): Dp {
    val maximumWidth = if (largeLayout) {
        BottomChromeMaxGroupWidthLarge
    } else {
        BottomChromeMaxGroupWidthCompact
    }
    return availableWidth.coerceAtMost(maximumWidth)
}

internal fun bottomChromeMiniPlayerExpandedWidth(
    chromeWidthLimit: Dp,
    collapsedNavWidth: Dp,
    chromeSpacing: Dp,
    minimumWidth: Dp,
    expandedNavWidth: Dp
): Dp = (chromeWidthLimit - collapsedNavWidth - chromeSpacing)
    .coerceAtLeast(minimumWidth)
    .coerceAtMost(expandedNavWidth)

data class BottomChromeNavItem(
    val icon: ImageVector,
    val label: String,
    val route: String
)

fun bottomChromeOverlayHeight(largeLayout: Boolean, miniPlayerVisible: Boolean = true): Dp = when {
    largeLayout && miniPlayerVisible -> BottomChromeOverlayHeightLargeWithMini
    largeLayout -> BottomChromeOverlayHeightLargeNoMini
    miniPlayerVisible -> BottomChromeOverlayHeightCompactWithMini
    else -> BottomChromeOverlayHeightCompactNoMini
}

internal fun resolveBottomNavItemContainerColor(
    activeContainer: Color,
    selectedProgress: Float
): Color {
    val resolvedSelectedProgress = selectedProgress.coerceIn(0f, 1f)
    if (resolvedSelectedProgress <= 0f) return Color.Transparent
    return activeContainer.copy(alpha = activeContainer.alpha * resolvedSelectedProgress)
}

/**
 * 全部 8 个一级路由定义（用于 HorizontalPager 和平板左侧导航栏）。
 */
fun bottomChromeNavItems(): List<BottomChromeNavItem> = listOf(
    BottomChromeNavItem(Icons.Rounded.Home, appString(R.string.ui_library), Routes.Library),
    BottomChromeNavItem(Icons.Rounded.Search, appString(R.string.ui_search), Routes.Search),
    BottomChromeNavItem(Icons.Rounded.Whatshot, appString(R.string.ui_popular), Routes.HotListening),
    BottomChromeNavItem(Icons.Rounded.Favorite, appString(R.string.ui_favorites), "playlist_system/favorites"),
    BottomChromeNavItem(Icons.AutoMirrored.Rounded.QueueMusic, appString(R.string.ui_playlists), "playlists"),
    BottomChromeNavItem(Icons.Rounded.Folder, appString(R.string.ui_groups), "groups"),
    BottomChromeNavItem(Icons.Rounded.Route, appString(R.string.ui_asmr_dashboard), "listening_calendar"),
    BottomChromeNavItem(Icons.Rounded.Settings, appString(R.string.ui_settings), "settings")
)

/**
 * 手机端底部固定 4 格核心导航栏（图标 + 中文标签，无翻页切换按钮）。
 */
fun phoneBottomNavItems(): List<BottomChromeNavItem> = listOf(
    BottomChromeNavItem(Icons.Rounded.Home, appString(R.string.ui_library), Routes.Library),
    BottomChromeNavItem(Icons.Rounded.Search, appString(R.string.ui_search), Routes.Search),
    BottomChromeNavItem(Icons.Rounded.Whatshot, appString(R.string.ui_popular), Routes.HotListening),
    BottomChromeNavItem(Icons.Rounded.Favorite, appString(R.string.ui_favorites), "playlist_system/favorites")
)

fun isPrimaryRoute(route: String?): Boolean {
    if (route.isNullOrBlank()) return false
    return route in setOf(
        Routes.Library,
        Routes.Search,
        Routes.HotListening,
        "playlist_system/favorites",
        "playlists",
        "groups",
        "settings",
        "listening_calendar"
    )
}

fun resolvePrimaryRoute(
    currentRoute: String?,
    lastPrimaryRoute: String?,
    playlistSystemType: String? = null
): String {
    return when {
        currentRoute == Routes.Library -> Routes.Library
        currentRoute == Routes.Search -> Routes.Search
        currentRoute == Routes.SearchAssist -> Routes.Search
        currentRoute == Routes.SearchAssistPattern -> Routes.Search
        currentRoute == Routes.HotListening -> Routes.HotListening
        currentRoute == "playlists" -> "playlists"
        currentRoute == "groups" -> "groups"
        currentRoute == "settings" -> "settings"
        currentRoute == "listening_calendar" -> "listening_calendar"
        currentRoute == "playlist_system/{type}" && playlistSystemType == "favorites" -> "playlist_system/favorites"
        currentRoute == "playlist/{playlistId}/{playlistName}" -> "playlists"
        currentRoute == "group/{groupId}/{groupName}" -> "groups"
        currentRoute == "library_filter" -> Routes.Library
        currentRoute?.startsWith("album_detail") == true -> lastPrimaryRoute ?: Routes.Library
        else -> lastPrimaryRoute ?: Routes.Library
    }
}

@Composable
fun BottomChrome(
    activeRoute: String,
    selectionProgresses: Map<String, Float> = mapOf(activeRoute to 1f),
    miniPlayerVisible: Boolean,
    miniPlayerDisplayMode: MiniPlayerDisplayMode,
    onMiniPlayerDisplayModeChange: (MiniPlayerDisplayMode) -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenQueue: () -> Unit,
    onNavigate: (String) -> Unit,
    miniPlayerPlayFeedbackSignal: Long = 0L,
    largeLayout: Boolean = false,
    modifier: Modifier = Modifier,
    navItems: List<BottomChromeNavItem> = phoneBottomNavItems(),
    animateSelection: Boolean = false,
    miniPlayerContent: (@Composable (Modifier) -> Unit)? = null
) {
    val colorScheme = AsmrTheme.colorScheme
    val maxGroupWidth = if (largeLayout) BottomChromeMaxGroupWidthLarge else BottomChromeMaxGroupWidthCompact
    val barHeight = if (largeLayout) BottomNavBarHeightLarge else BottomNavBarHeightCompact
    val barShape = RoundedCornerShape(24.dp)
    val barSurfaceColor = if (colorScheme.isDark) {
        colorScheme.surface.copy(alpha = 0.96f)
    } else {
        colorScheme.surface.copy(alpha = 0.98f)
    }
    val barBorderColor = if (colorScheme.isDark) {
        Color.White.copy(alpha = 0.10f)
    } else {
        colorScheme.primaryStrong.copy(alpha = 0.12f)
    }
    val activeIndicatorColor = if (colorScheme.isDark) {
        colorScheme.primary.copy(alpha = 0.22f).compositeOver(barSurfaceColor)
    } else {
        colorScheme.primary.copy(alpha = 0.14f).compositeOver(barSurfaceColor)
    }

    val displayedNavItems = remember(navItems) {
        if (navItems.size <= 5) navItems else navItems.take(4)
    }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = maxGroupWidth)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedVisibility(
                visible = miniPlayerVisible,
                enter = fadeIn(tween(180)) + expandVertically(
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    expandFrom = Alignment.Bottom
                ),
                exit = fadeOut(tween(140)) + shrinkVertically(
                    animationSpec = spring(stiffness = Spring.StiffnessMedium),
                    shrinkTowards = Alignment.Bottom
                )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(BottomChromeMiniPlayerTag)
                        .consumeTapThrough()
                ) {
                    if (miniPlayerContent != null) {
                        miniPlayerContent(Modifier.fillMaxWidth())
                    } else {
                        MiniPlayer(
                            displayMode = MiniPlayerDisplayMode.Expanded,
                            onDisplayModeChange = onMiniPlayerDisplayModeChange,
                            onOpenNowPlaying = onOpenNowPlaying,
                            onOpenQueue = onOpenQueue,
                            playFeedbackSignal = miniPlayerPlayFeedbackSignal,
                            largeLayout = largeLayout,
                            allowCollapse = false,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(barHeight)
                    .testTag(BottomNavBarTag)
                    .consumeTapThrough(),
                shape = barShape,
                color = barSurfaceColor,
                border = BorderStroke(1.dp, barBorderColor),
                shadowElevation = if (colorScheme.isDark) 6.dp else 10.dp,
                tonalElevation = 0.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight()
                        .padding(horizontal = 6.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    displayedNavItems.forEach { item ->
                        val isSelected = item.route == activeRoute
                        val targetSelectionProgress = if (isSelected) {
                            1f
                        } else {
                            (selectionProgresses[item.route] ?: 0f).coerceIn(0f, 1f)
                        }
                        val labelColor by animateColorAsState(
                            targetValue = if (isSelected) colorScheme.primaryStrong else colorScheme.textSecondary,
                            animationSpec = tween(180),
                            label = "bottomNavLabelColor:${item.route}"
                        )
                        val pillColor = resolveBottomNavItemContainerColor(
                            activeContainer = activeIndicatorColor,
                            selectedProgress = targetSelectionProgress
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(18.dp))
                                .testTag("bottomNavItem:${item.route}")
                                .semantics {
                                    selected = isSelected
                                }
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Tab,
                                    onClick = { onNavigate(item.route) }
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(50.dp)
                                    .height(30.dp)
                                    .clip(RoundedCornerShape(15.dp))
                                    .background(pillColor),
                                contentAlignment = Alignment.Center
                            ) {
                                AnimatedNavigationIcon(
                                    icon = item.icon,
                                    route = item.route,
                                    label = null,
                                    selectionProgress = { targetSelectionProgress },
                                    modifier = Modifier.size(if (largeLayout) 23.dp else 21.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = item.label,
                                color = labelColor,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = if (largeLayout) 12.sp else 11.sp,
                                    lineHeight = if (largeLayout) 14.sp else 13.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
