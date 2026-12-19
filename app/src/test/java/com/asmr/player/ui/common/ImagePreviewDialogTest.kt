package com.asmr.player.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.core.app.ApplicationProvider
import com.asmr.player.ui.createEaraComposeRule
import com.asmr.player.ui.theme.AsmrPlayerTheme
import com.asmr.player.util.MessageManager
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ImagePreviewDialogTest {

    @get:Rule
    val composeRule = createEaraComposeRule()

    @Before
    fun resetPrefs() {
        resetSavedImagePreviewReadingMode(ApplicationProvider.getApplicationContext())
    }

    @Test
    fun singleImage_hidesNavigationAndClosesFromTopRight() {
        var dismissCount = 0

        composeRule.setContent {
            AsmrPlayerTheme {
                ImagePreviewDialog(
                    request = ImagePreviewRequest(
                        items = listOf(sampleItem("a"))
                    ),
                    messageManager = MessageManager(),
                    onDismiss = { dismissCount++ },
                    pageContent = { _, _, _ ->
                        Box(modifier = androidx.compose.ui.Modifier.fillMaxSize())
                    }
                )
            }
        }

        composeRule.onAllNodesWithTag(IMAGE_PREVIEW_COUNT_TAG).assertCountEquals(0)
        composeRule.onAllNodesWithTag(IMAGE_PREVIEW_PREV_TAG).assertCountEquals(0)
        composeRule.onAllNodesWithTag(IMAGE_PREVIEW_NEXT_TAG).assertCountEquals(0)
        composeRule.onNodeWithTag(IMAGE_PREVIEW_OPEN_EXTERNAL_TAG, useUnmergedTree = true).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.TestTag, IMAGE_PREVIEW_OPEN_EXTERNAL_TAG)
        )
        composeRule.onNodeWithTag(IMAGE_PREVIEW_SAVE_TO_GALLERY_TAG, useUnmergedTree = true).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.TestTag, IMAGE_PREVIEW_SAVE_TO_GALLERY_TAG)
        )

        composeRule.onNodeWithTag(IMAGE_PREVIEW_CLOSE_TAG, useUnmergedTree = true).performClick()

        assertEquals(1, dismissCount)
    }

    @Test
    fun multiImage_showsCountAndNavigationButtons() {
        composeRule.setContent {
            AsmrPlayerTheme {
                ImagePreviewDialog(
                    request = ImagePreviewRequest(
                        items = listOf(sampleItem("a"), sampleItem("b")),
                        initialIndex = 0
                    ),
                    messageManager = MessageManager(),
                    onDismiss = {},
                    pageContent = { _, _, _ ->
                        Box(modifier = androidx.compose.ui.Modifier.fillMaxSize())
                    }
                )
            }
        }

        composeRule.onNodeWithTag(IMAGE_PREVIEW_COUNT_TAG, useUnmergedTree = true).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.TestTag, IMAGE_PREVIEW_COUNT_TAG)
        )
        composeRule.onNodeWithTag(IMAGE_PREVIEW_PREV_TAG, useUnmergedTree = true).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.TestTag, IMAGE_PREVIEW_PREV_TAG)
        )
        composeRule.onNodeWithTag(IMAGE_PREVIEW_NEXT_TAG, useUnmergedTree = true).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.TestTag, IMAGE_PREVIEW_NEXT_TAG)
        )
    }

    @Test
    fun fullscreenLayout_usesDeepGrayOverlayAndStableSpacing() {
        assertEquals(Color(0xFF202124), ImagePreviewOverlayColor)
        assertEquals(6, DefaultImagePreviewLayoutSpec.imageViewportPaddingDp)
        assertEquals(8, DefaultImagePreviewLayoutSpec.toolbarVerticalPaddingDp)
        assertEquals(8, DefaultImagePreviewLayoutSpec.footerVerticalPaddingDp)
    }

    @Test
    fun zoomedState_hidesNavigationButtons() {
        composeRule.setContent {
            AsmrPlayerTheme {
                ImagePreviewDialog(
                    request = ImagePreviewRequest(
                        items = listOf(sampleItem("a"), sampleItem("b")),
                        initialIndex = 0
                    ),
                    messageManager = MessageManager(),
                    onDismiss = {},
                    pageContent = { item, _, onStateChange ->
                        LaunchedEffect(item.key) {
                            onStateChange(ImagePreviewTransformState(scale = 2f, offset = Offset(24f, 0f)))
                        }
                        Box(modifier = androidx.compose.ui.Modifier.fillMaxSize())
                    }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag(IMAGE_PREVIEW_PREV_TAG).assertCountEquals(0)
        composeRule.onAllNodesWithTag(IMAGE_PREVIEW_NEXT_TAG).assertCountEquals(0)
    }

    @Test
    fun lazyPrepareImage_onlyResolvesVisitedPages() {
        var prepareCount by mutableIntStateOf(0)

        composeRule.setContent {
            AsmrPlayerTheme {
                ImagePreviewDialog(
                    request = ImagePreviewRequest(
                        items = listOf(
                            sampleLazyItem("a") { prepareCount++ },
                            sampleLazyItem("b") { prepareCount++ }
                        ),
                        initialIndex = 0
                    ),
                    messageManager = MessageManager(),
                    onDismiss = {},
                    pageContent = { _, _, _ ->
                        Box(modifier = androidx.compose.ui.Modifier.fillMaxSize())
                    }
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) { prepareCount == 1 }
        composeRule.onNodeWithTag(IMAGE_PREVIEW_NEXT_TAG, useUnmergedTree = true).performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) { prepareCount == 2 }
    }

    @Test
    fun tapZonesAndZoomClamp_behaveCorrectlyAcrossReadingModes() {
        assertEquals(
            ImagePreviewTapAction.PreviousPage,
            resolveImagePreviewTapAction(0.1f, ImagePreviewReadingMode.HorizontalLtr, canNavigate = true)
        )
        assertEquals(
            ImagePreviewTapAction.ToggleHud,
            resolveImagePreviewTapAction(0.5f, ImagePreviewReadingMode.HorizontalLtr, canNavigate = true)
        )
        assertEquals(
            ImagePreviewTapAction.NextPage,
            resolveImagePreviewTapAction(0.9f, ImagePreviewReadingMode.HorizontalLtr, canNavigate = true)
        )
        assertEquals(
            ImagePreviewTapAction.NextPage,
            resolveImagePreviewTapAction(0.1f, ImagePreviewReadingMode.HorizontalRtl, canNavigate = true)
        )
        assertEquals(
            ImagePreviewTapAction.PreviousPage,
            resolveImagePreviewTapAction(0.9f, ImagePreviewReadingMode.HorizontalRtl, canNavigate = true)
        )
        assertEquals(
            ImagePreviewTapAction.ToggleHud,
            resolveImagePreviewTapAction(0.1f, ImagePreviewReadingMode.VerticalScroll, canNavigate = true)
        )

        assertEquals(Offset.Zero, clampImagePreviewOffset(Offset(100f, 100f), 1f, 400f, 800f))
        val clamped = clampImagePreviewOffset(Offset(500f, -900f), 2f, 400f, 800f)
        assertEquals(200f, clamped.x, 0.01f)
        assertEquals(-400f, clamped.y, 0.01f)
    }

    @Test
    fun horizontalSwipe_flipsPagesWithDefaultImagePreviewPage() {
        composeRule.setContent {
            AsmrPlayerTheme {
                ImagePreviewDialog(
                    request = ImagePreviewRequest(
                        items = listOf(sampleItem("a"), sampleItem("b"), sampleItem("c")),
                        initialIndex = 0
                    ),
                    messageManager = MessageManager(),
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("1 / 3").assertIsDisplayed()
        composeRule.onNodeWithTag(IMAGE_PREVIEW_PAGER_TAG, useUnmergedTree = true)
            .performTouchInput { swipeLeft() }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runCatching { composeRule.onNodeWithText("2 / 3").assertIsDisplayed(); true }.getOrDefault(false)
        }
        composeRule.onNodeWithTag(IMAGE_PREVIEW_PAGER_TAG, useUnmergedTree = true)
            .performTouchInput { swipeRight() }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runCatching { composeRule.onNodeWithText("1 / 3").assertIsDisplayed(); true }.getOrDefault(false)
        }
    }

    @Test
    fun readingModeToggle_switchesBetweenLtrRtlAndVerticalScrollPreservingPage() {
        composeRule.setContent {
            AsmrPlayerTheme {
                ImagePreviewDialog(
                    request = ImagePreviewRequest(
                        items = listOf(sampleItem("a"), sampleItem("b"), sampleItem("c")),
                        initialIndex = 1
                    ),
                    messageManager = MessageManager(),
                    onDismiss = {},
                    pageContent = { _, _, _ ->
                        Box(modifier = androidx.compose.ui.Modifier.fillMaxSize())
                    }
                )
            }
        }

        composeRule.onNodeWithText("左右翻页").assertIsDisplayed()
        composeRule.onNodeWithText("2 / 3").assertIsDisplayed()

        // Switch to RTL manga mode
        composeRule.onNodeWithTag(IMAGE_PREVIEW_READING_MODE_TAG, useUnmergedTree = true).performClick()
        composeRule.onNodeWithText("日漫右翻").assertIsDisplayed()
        composeRule.onNodeWithText("2 / 3").assertIsDisplayed()

        // Switch to vertical continuous scroll mode
        composeRule.onNodeWithTag(IMAGE_PREVIEW_READING_MODE_TAG, useUnmergedTree = true).performClick()
        composeRule.onNodeWithText("上下滚动").assertIsDisplayed()
        composeRule.onNodeWithTag(IMAGE_PREVIEW_VERTICAL_LIST_TAG, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("2 / 3").assertIsDisplayed()

        // Cycle back to LTR horizontal paging
        composeRule.onNodeWithTag(IMAGE_PREVIEW_READING_MODE_TAG, useUnmergedTree = true).performClick()
        composeRule.onNodeWithText("左右翻页").assertIsDisplayed()
        composeRule.onNodeWithTag(IMAGE_PREVIEW_PAGER_TAG, useUnmergedTree = true).assertIsDisplayed()
    }

    private fun sampleItem(key: String): ImagePreviewItem {
        return ImagePreviewItem(
            key = key,
            title = "Image $key",
            imageModel = "mock://$key",
            openPathOrUrl = "https://example.com/$key.jpg"
        )
    }

    private fun sampleLazyItem(key: String, onPrepare: () -> Unit): ImagePreviewItem {
        return ImagePreviewItem(
            key = key,
            title = "Image $key",
            openPathOrUrl = "https://example.com/$key.jpg",
            prepareImage = {
                onPrepare()
                ImagePreviewPreparedItem(
                    imageModel = "mock://$key",
                    openPathOrUrl = "https://example.com/$key.jpg"
                )
            }
        )
    }
}
