package com.asmr.player.ui.nav

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.asmr.player.BuildConfig
import com.asmr.player.R
import com.asmr.player.i18n.appString
import com.asmr.player.ui.theme.AsmrTheme

const val AppDrawerTag = "appNavigationDrawer"
const val AppDrawerMenuButtonTag = "appDrawerMenuButton"

@Composable
fun AppNavigationDrawerSheet(
    activeRoute: String,
    asmrOneLoggedIn: Boolean,
    asmrOneUsername: String,
    dlsiteLoggedIn: Boolean,
    activeTaskCount: Int,
    onNavigatePrimary: (String) -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenAsmrOneLogin: () -> Unit,
    onOpenAsmrOneFavorites: () -> Unit,
    onOpenDlsiteLogin: () -> Unit
) {
    val colorScheme = AsmrTheme.colorScheme
    val itemColors = NavigationDrawerItemDefaults.colors(
        selectedContainerColor = colorScheme.primary.copy(alpha = if (colorScheme.isDark) 0.22f else 0.14f),
        selectedIconColor = colorScheme.primaryStrong,
        selectedTextColor = colorScheme.primaryStrong,
        unselectedIconColor = colorScheme.textSecondary,
        unselectedTextColor = colorScheme.textPrimary,
        unselectedContainerColor = Color.Transparent
    )

    ModalDrawerSheet(
        modifier = Modifier
            .width(304.dp)
            .fillMaxHeight()
            .testTag(AppDrawerTag),
        drawerContainerColor = colorScheme.surface,
        drawerContentColor = colorScheme.onSurface,
        windowInsets = WindowInsets(0, 0, 0, 0)
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // 顶部品牌区
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(colorScheme.primary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = colorScheme.primaryStrong,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.textPrimary
                    )
                    Text(
                        text = "v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.textSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // 账号管理区
            Text(
                text = "账号与云端",
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.textSecondary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
            DrawerAccountCard(
                icon = Icons.Rounded.AccountCircle,
                title = "asmr.one 账号",
                subtitle = if (asmrOneLoggedIn) {
                    asmrOneUsername.ifBlank { "已登录" }
                } else {
                    "点击登录查看云端收藏与歌单"
                },
                isLoggedIn = asmrOneLoggedIn,
                onClick = onOpenAsmrOneLogin,
                trailingActionLabel = if (asmrOneLoggedIn) "收藏" else null,
                onTrailingAction = if (asmrOneLoggedIn) onOpenAsmrOneFavorites else null
            )
            Spacer(modifier = Modifier.height(4.dp))
            DrawerAccountCard(
                icon = Icons.Rounded.Person,
                title = appString(R.string.ui_dlsite_account),
                subtitle = if (dlsiteLoggedIn) "已登录 · 已购曲库可用" else "点击登录已购作品与 Play",
                isLoggedIn = dlsiteLoggedIn,
                onClick = onOpenDlsiteLogin
            )

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                color = colorScheme.textSecondary.copy(alpha = 0.14f)
            )

            // 核心导航
            Text(
                text = "浏览与播放",
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.textSecondary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
            )
            DrawerNavEntry(
                icon = Icons.Rounded.Home,
                label = appString(R.string.ui_library),
                selected = activeRoute == Routes.Library,
                colors = itemColors,
                onClick = { onNavigatePrimary(Routes.Library) }
            )
            DrawerNavEntry(
                icon = Icons.Rounded.Search,
                label = appString(R.string.ui_search),
                selected = activeRoute == Routes.Search,
                colors = itemColors,
                onClick = { onNavigatePrimary(Routes.Search) }
            )
            DrawerNavEntry(
                icon = Icons.Rounded.Whatshot,
                label = appString(R.string.ui_popular),
                selected = activeRoute == Routes.HotListening,
                colors = itemColors,
                onClick = { onNavigatePrimary(Routes.HotListening) }
            )
            DrawerNavEntry(
                icon = Icons.Rounded.Favorite,
                label = appString(R.string.ui_favorites),
                selected = activeRoute == "playlist_system/favorites",
                colors = itemColors,
                onClick = { onNavigatePrimary("playlist_system/favorites") }
            )

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                color = colorScheme.textSecondary.copy(alpha = 0.14f)
            )

            // 整理与工具
            Text(
                text = "管理与工具",
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.textSecondary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
            )
            DrawerNavEntry(
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                label = appString(R.string.ui_playlists),
                selected = activeRoute == "playlists",
                colors = itemColors,
                onClick = { onNavigatePrimary("playlists") }
            )
            DrawerNavEntry(
                icon = Icons.Rounded.Folder,
                label = appString(R.string.ui_groups),
                selected = activeRoute == "groups",
                colors = itemColors,
                onClick = { onNavigatePrimary("groups") }
            )
            DrawerNavEntry(
                icon = Icons.Rounded.Inbox,
                label = appString(R.string.ui_tasks),
                selected = activeRoute == "downloads",
                badgeText = if (activeTaskCount > 0) activeTaskCount.toString() else null,
                colors = itemColors,
                onClick = onOpenDownloads
            )
            DrawerNavEntry(
                icon = Icons.Rounded.Route,
                label = appString(R.string.ui_asmr_dashboard),
                selected = activeRoute == "listening_calendar",
                colors = itemColors,
                onClick = { onNavigatePrimary("listening_calendar") }
            )
            DrawerNavEntry(
                icon = Icons.Rounded.Settings,
                label = appString(R.string.ui_settings),
                selected = activeRoute == "settings",
                colors = itemColors,
                onClick = { onNavigatePrimary("settings") }
            )
        }
    }
}

@Composable
private fun DrawerNavEntry(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    colors: androidx.compose.material3.NavigationDrawerItemColors,
    badgeText: String? = null,
    onClick: () -> Unit
) {
    NavigationDrawerItem(
        icon = { Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(21.dp)) },
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        badge = badgeText?.let { count ->
            {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = AsmrTheme.colorScheme.primary
                ) {
                    Text(
                        text = count,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                }
            }
        },
        selected = selected,
        onClick = onClick,
        colors = colors,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.height(46.dp)
    )
}

@Composable
private fun DrawerAccountCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isLoggedIn: Boolean,
    onClick: () -> Unit,
    trailingActionLabel: String? = null,
    onTrailingAction: (() -> Unit)? = null
) {
    val colorScheme = AsmrTheme.colorScheme
    val statusColor = if (isLoggedIn) colorScheme.primaryStrong else colorScheme.textSecondary
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.surfaceVariant.copy(alpha = if (colorScheme.isDark) 0.42f else 0.58f),
        border = BorderStroke(0.6.dp, statusColor.copy(alpha = 0.22f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = statusColor,
                modifier = Modifier.size(22.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = statusColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = if (isLoggedIn) appString(R.string.ui_logged_in) else appString(R.string.ui_not_logged_in),
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!trailingActionLabel.isNullOrBlank() && onTrailingAction != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = colorScheme.primary.copy(alpha = 0.16f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onTrailingAction)
                ) {
                    Text(
                        text = trailingActionLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.primaryStrong,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}
