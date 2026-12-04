package com.asmr.player.ui.nav

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.asmr.player.ui.createEaraComposeRule
import com.asmr.player.ui.player.MiniPlayerDisplayMode
import com.asmr.player.ui.theme.AsmrPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val BOTTOM_CHROME_UNDERLAY_TAG = "bottomChromeUnderlay"

@RunWith(AndroidJUnit4::class)
class BottomChromeTest {
    @get:Rule
    val composeRule = createEaraComposeRule()

    @Test
    fun blankAreaTap_doesNotPassThroughToUnderlyingContent() {
        var underlayClicks = 0

        composeRule.setContent {
            AsmrPlayerTheme {
                Box(modifier = Modifier.size(width = 360.dp, height = 160.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag(BOTTOM_CHROME_UNDERLAY_TAG)
                            .clickable { underlayClicks++ }
                    )
                    BottomChrome(
                        activeRoute = Routes.Library,
                        miniPlayerVisible = false,
                        miniPlayerDisplayMode = MiniPlayerDisplayMode.Expanded,
                        onMiniPlayerDisplayModeChange = {},
                        onOpenNowPlaying = {},
                        onOpenQueue = {},
                        onNavigate = {},
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        composeRule.onNodeWithTag(BottomNavBarTag)
            .performTouchInput {
                down(centerLeft.copy(y = 4f))
                up()
            }

        composeRule.runOnIdle {
            assertEquals(0, underlayClicks)
        }
    }

    @Test
    fun fourCoreTabs_renderWithLabelsAndInvokeNavigationWithoutOverflowToggle() {
        var lastRoute: String? = null

        composeRule.setContent {
            AsmrPlayerTheme {
                BottomChrome(
                    activeRoute = Routes.Library,
                    miniPlayerVisible = false,
                    miniPlayerDisplayMode = MiniPlayerDisplayMode.Expanded,
                    onMiniPlayerDisplayModeChange = {},
                    onOpenNowPlaying = {},
                    onOpenQueue = {},
                    onNavigate = { lastRoute = it },
                    modifier = Modifier.size(width = 360.dp, height = 160.dp)
                )
            }
        }

        phoneBottomNavItems().forEach { item ->
            composeRule.onNodeWithTag("bottomNavItem:${item.route}").assertIsDisplayed()
            composeRule.onNodeWithText(item.label).assertIsDisplayed()
        }
        composeRule.onNodeWithTag("bottomNavItem:${Routes.Library}").assertIsSelected()
        composeRule.onNodeWithTag("bottomNavItem:$BottomNavOverflowTag").assertDoesNotExist()

        composeRule.onNodeWithTag("bottomNavItem:${Routes.Search}").performClick()

        composeRule.runOnIdle {
            assertEquals(Routes.Search, lastRoute)
        }
    }

    @Test
    fun miniPlayerStacksAboveBottomNavBarWithoutCollapsingTabs() {
        composeRule.setContent {
            AsmrPlayerTheme {
                BottomChrome(
                    activeRoute = Routes.Library,
                    miniPlayerVisible = true,
                    miniPlayerDisplayMode = MiniPlayerDisplayMode.Expanded,
                    onMiniPlayerDisplayModeChange = {},
                    onOpenNowPlaying = {},
                    onOpenQueue = {},
                    onNavigate = {},
                    modifier = Modifier.size(width = 360.dp, height = 180.dp),
                    miniPlayerContent = { miniModifier ->
                        Box(
                            modifier = miniModifier.height(56.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("MiniPlayerContent")
                        }
                    }
                )
            }
        }

        val miniBounds = composeRule.onNodeWithTag(BottomChromeMiniPlayerTag).getUnclippedBoundsInRoot()
        val navBounds = composeRule.onNodeWithTag(BottomNavBarTag).getUnclippedBoundsInRoot()
        assertTrue("MiniPlayer 应位于底栏上方", miniBounds.bottom <= navBounds.top)
        phoneBottomNavItems().forEach { item ->
            composeRule.onNodeWithTag("bottomNavItem:${item.route}").assertIsDisplayed()
        }
    }

    @Test
    fun navigationDrawer_displaysAccountsAndMenuItems() {
        var openedLogin = false
        var openedRoute: String? = null

        composeRule.setContent {
            AsmrPlayerTheme {
                AppNavigationDrawerSheet(
                    activeRoute = Routes.Library,
                    asmrOneLoggedIn = true,
                    asmrOneUsername = "tester",
                    dlsiteLoggedIn = false,
                    activeTaskCount = 2,
                    onNavigatePrimary = { openedRoute = it },
                    onOpenDownloads = {},
                    onOpenAsmrOneLogin = { openedLogin = true },
                    onOpenAsmrOneFavorites = {},
                    onOpenDlsiteLogin = {}
                )
            }
        }

        composeRule.onNodeWithText("asmr.one 账号").assertIsDisplayed()
        composeRule.onNodeWithText("tester").assertIsDisplayed()
        composeRule.onNodeWithText("asmr.one 账号").performClick()
        composeRule.onNodeWithText("设置").performScrollTo().performClick()

        composeRule.runOnIdle {
            assertTrue(openedLogin)
            assertEquals("settings", openedRoute)
        }
    }
}
