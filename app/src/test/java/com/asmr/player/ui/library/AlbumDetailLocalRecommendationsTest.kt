package com.asmr.player.ui.library

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.asmr.player.data.remote.scraper.DlsiteRecommendations
import com.asmr.player.data.remote.scraper.DlsiteRecommendedWork
import com.asmr.player.data.remote.scraper.mergeDlsiteRecommendations
import com.asmr.player.domain.model.Album
import com.asmr.player.ui.createEaraComposeRule
import com.asmr.player.ui.theme.AsmrPlayerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class AlbumDetailLocalRecommendationsTest {

    @get:Rule
    val composeRule = createEaraComposeRule()

    @Test
    fun resolveDlsiteRecommendationWorkNo_extractsRjVjBjFromAllLocalAlbumFields() {
        assertEquals(
            "RJ01554925",
            resolveDlsiteRecommendationWorkNo("rj01554925", null)
        )
        assertEquals(
            "VJ01005620",
            resolveDlsiteRecommendationWorkNo(
                routeRj = null,
                localAlbum = Album(title = "本地作品", path = "/storage/local", workId = "vj01005620")
            )
        )
        assertEquals(
            "BJ02370869",
            resolveDlsiteRecommendationWorkNo(
                routeRj = null,
                localAlbum = Album(title = "[社团] BJ02370869 作品名", path = "/storage/local")
            )
        )
        assertEquals(
            "RJ123456",
            resolveDlsiteRecommendationWorkNo(
                routeRj = null,
                localAlbum = Album(
                    title = "未命名专辑",
                    path = "/storage/local/other",
                    downloadPath = "/storage/emulated/0/Download/RJ123456"
                )
            )
        )
    }

    @Test
    fun resolveDlsiteRecommendationWorkNo_decodesSafContentUriPaths() {
        val safUri = "content://com.android.externalstorage.documents/tree/primary%3AASMR/document/primary%3AASMR%2FRJ01234567"
        val album = Album(
            title = "SAF 导入作品",
            path = safUri,
            localPath = safUri
        )

        assertEquals("RJ01234567", resolveDlsiteRecommendationWorkNo(null, album))
    }

    @Test
    fun resolveDlsiteRecommendationWorkNo_ignoresNonDlsiteOrMissingCodes() {
        val japaneseAsmrOnly = Album(
            title = "JP-ASMR 作品",
            path = "web://rj/UND353674",
            workId = "UND353674",
            rjCode = "UND353674"
        )
        val untaggedLocal = Album(
            title = "普通本地录音 RJ123",
            path = "/storage/emulated/0/Music/MyAlbum"
        )

        assertEquals("", resolveDlsiteRecommendationWorkNo(null, japaneseAsmrOnly))
        assertEquals("", resolveDlsiteRecommendationWorkNo("UND353674", japaneseAsmrOnly))
        assertEquals("", resolveDlsiteRecommendationWorkNo(null, untaggedLocal))
    }

    @Test
    fun albumDetailOnlineLoadPlan_triggersOnlyRecommendationsForLocalAlbumsWithDlsiteWorkNo() {
        assertEquals(
            AlbumDetailOnlineLoadPlan(
                loadDlsite = false,
                loadDlsiteRecommendations = true,
                loadAsmrOne = true,
                loadDlsitePlay = false
            ),
            albumDetailOnlineLoadPlan(
                selectedTab = 0,
                hasResolvedInitialDlsiteTarget = false,
                isInitialRouteReady = true,
                hasValidLocalRj = true,
                hasValidLocalDlsiteWorkNo = true
            )
        )
        assertEquals(
            AlbumDetailOnlineLoadPlan(
                loadDlsite = false,
                loadDlsiteRecommendations = false,
                loadAsmrOne = true,
                loadDlsitePlay = false
            ),
            albumDetailOnlineLoadPlan(
                selectedTab = 0,
                hasResolvedInitialDlsiteTarget = false,
                isInitialRouteReady = true,
                hasValidLocalRj = true,
                hasValidLocalDlsiteWorkNo = false
            )
        )
        assertEquals(
            AlbumDetailOnlineLoadPlan(),
            albumDetailOnlineLoadPlan(
                selectedTab = 0,
                hasResolvedInitialDlsiteTarget = false,
                isInitialRouteReady = false,
                hasValidLocalRj = true,
                hasValidLocalDlsiteWorkNo = true
            )
        )
    }

    @Test
    fun shouldShowLocalDlsiteRecommendationsLoading_handlesAllStatesGracefully() {
        assertFalse(
            shouldShowLocalDlsiteRecommendationsLoading(
                hasRecommendationWorkNo = false,
                hasRecommendations = false,
                isLoadingRecommendations = true,
                hasLoadedRecommendations = false
            )
        )
        assertTrue(
            shouldShowLocalDlsiteRecommendationsLoading(
                hasRecommendationWorkNo = true,
                hasRecommendations = false,
                isLoadingRecommendations = false,
                hasLoadedRecommendations = false
            )
        )
        assertTrue(
            shouldShowLocalDlsiteRecommendationsLoading(
                hasRecommendationWorkNo = true,
                hasRecommendations = false,
                isLoadingRecommendations = true,
                hasLoadedRecommendations = false
            )
        )
        assertFalse(
            shouldShowLocalDlsiteRecommendationsLoading(
                hasRecommendationWorkNo = true,
                hasRecommendations = false,
                isLoadingRecommendations = false,
                hasLoadedRecommendations = true
            )
        )
        assertFalse(
            shouldShowLocalDlsiteRecommendationsLoading(
                hasRecommendationWorkNo = true,
                hasRecommendations = true,
                isLoadingRecommendations = true,
                hasLoadedRecommendations = false
            )
        )
    }

    @Test
    fun fetchDlsiteRecommendationsSafely_loadsValidRjSkipsInvalidAndSwallowsNetworkErrors() = runBlocking {
        var fetchCalls = 0
        val expected = DlsiteRecommendations(
            alsoBoughtWorks = listOf(
                DlsiteRecommendedWork(
                    rjCode = "RJ01000002",
                    title = "推荐作品",
                    coverUrl = "https://img.dlsite.jp/example.jpg"
                )
            )
        )

        val loaded = fetchDlsiteRecommendationsSafely(" rj01000001 ") { workNo ->
            fetchCalls++
            assertEquals("RJ01000001", workNo)
            expected
        }
        assertEquals(expected, loaded)
        assertEquals(1, fetchCalls)

        val skipped = fetchDlsiteRecommendationsSafely("UND353674") {
            fetchCalls++
            expected
        }
        assertTrue(skipped.isEmpty())
        assertEquals(1, fetchCalls)

        val failed = fetchDlsiteRecommendationsSafely("RJ01000001") {
            throw IOException("offline")
        }
        assertTrue(failed.isEmpty())

        var caughtCancellation = false
        try {
            fetchDlsiteRecommendationsSafely("RJ01000001") {
                throw CancellationException("cancelled")
            }
        } catch (_: CancellationException) {
            caughtCancellation = true
        }
        assertTrue(caughtCancellation)
    }

    @Test
    fun mergeDlsiteRecommendations_mergesFallbackFieldsAndDeduplicates() {
        val primary = DlsiteRecommendations(
            circleWorks = listOf(
                DlsiteRecommendedWork(rjCode = "RJ01000001", title = "", coverUrl = "")
            ),
            alsoBoughtWorks = emptyList()
        )
        val fallback = DlsiteRecommendations(
            circleWorks = listOf(
                DlsiteRecommendedWork(
                    rjCode = "rj01000001",
                    title = "补全标题",
                    coverUrl = "https://img.dlsite.jp/cover1.jpg",
                    ribbon = "30%OFF"
                ),
                DlsiteRecommendedWork(
                    rjCode = "RJ01000002",
                    title = "社团新作",
                    coverUrl = "https://img.dlsite.jp/cover2.jpg"
                )
            ),
            alsoBoughtWorks = listOf(
                DlsiteRecommendedWork(
                    rjCode = "BJ02370869",
                    title = "也购买了",
                    coverUrl = "https://img.dlsite.jp/cover3.jpg"
                )
            )
        )

        val merged = mergeDlsiteRecommendations(primary, fallback)

        assertEquals(2, merged.circleWorks.size)
        assertEquals("补全标题", merged.circleWorks[0].title)
        assertEquals("https://img.dlsite.jp/cover1.jpg", merged.circleWorks[0].coverUrl)
        assertEquals("30%OFF", merged.circleWorks[0].ribbon)
        assertEquals("RJ01000002", merged.circleWorks[1].rjCode)
        assertEquals(listOf("BJ02370869"), merged.alsoBoughtWorks.map { it.rjCode })
    }

    @Test
    fun localBreadcrumbTab_rendersRecommendationsAndHandlesClickNavigation() {
        var openedRj: String? = null
        var openedWork: DlsiteRecommendedWork? = null
        val recommendedWork = DlsiteRecommendedWork(
            rjCode = "RJ01554999",
            title = "推荐耳语作品",
            coverUrl = ""
        )
        val album = Album(
            id = 0L,
            title = "本地专辑",
            path = "",
            rjCode = "RJ01554925"
        )

        composeRule.setContent {
            AsmrPlayerTheme {
                AlbumLocalBreadcrumbTab(
                    stateKey = "local-test-with-recs",
                    initialCurrentPath = "",
                    onPersistCurrentPath = {},
                    initialScroll = 0 to 0,
                    onPersistScroll = { _, _ -> },
                    topContentPadding = 0.dp,
                    animateIntro = false,
                    album = album,
                    header = { Text("本地头部") },
                    onPlayMediaItems = { _, _ -> },
                    onAddToQueue = { false },
                    onAddMediaItemsToQueue = {},
                    onAddMediaItemsToFavorites = {},
                    onOpenBatchPlaylistPicker = {},
                    preferredCurrentPath = "",
                    onTogglePreferredCurrentPath = { _, _ -> },
                    onAddToPlaylist = {},
                    onDownloadOnlineTrack = { _, _ -> },
                    onManageTrackTags = {},
                    onRemoveTrack = {},
                    onDeleteTreeEntry = { _, _ -> },
                    onToggleCoverFromImage = {},
                    onPreviewImages = {},
                    onPreviewFile = {},
                    onSubtitleGenerationError = {},
                    onSubtitleGenerationUnavailable = {},
                    onSubtitleGenerationQueued = {},
                    showPortraitSimilarWorks = true,
                    portraitSimilarWorksContent = { Text("相似作品推荐区块") },
                    showDlsiteRecommendations = true,
                    isLoadingDlsiteRecommendations = false,
                    dlsiteRecommendations = DlsiteRecommendations(
                        alsoBoughtWorks = listOf(recommendedWork)
                    ),
                    onOpenAlbumByRj = { rj, work ->
                        openedRj = rj
                        openedWork = work
                    }
                )
            }
        }

        composeRule.onAllNodes(hasScrollToNodeAction()).onFirst()
            .performScrollToNode(hasText("相似作品推荐区块"))
        composeRule.onNodeWithText("相似作品推荐区块").assertIsDisplayed()
        composeRule.onAllNodes(hasScrollToNodeAction()).onFirst()
            .performScrollToNode(hasText("购买了此作品的人也购买了这些作品"))
        composeRule.onNodeWithText("购买了此作品的人也购买了这些作品").assertIsDisplayed()
        composeRule.onNodeWithText("推荐耳语作品").performScrollTo().assertIsDisplayed().performClick()

        assertEquals("RJ01554999", openedRj)
        assertEquals(recommendedWork, openedWork)
    }

    @Test
    fun localBreadcrumbTab_hidesRecommendationsWhenNoDlsiteWorkNo() {
        val album = Album(
            id = 0L,
            title = "无番号本地专辑",
            path = ""
        )

        composeRule.setContent {
            AsmrPlayerTheme {
                AlbumLocalBreadcrumbTab(
                    stateKey = "local-test-no-rj",
                    initialCurrentPath = "",
                    onPersistCurrentPath = {},
                    initialScroll = 0 to 0,
                    onPersistScroll = { _, _ -> },
                    topContentPadding = 0.dp,
                    animateIntro = false,
                    album = album,
                    header = { Text("本地头部") },
                    onPlayMediaItems = { _, _ -> },
                    onAddToQueue = { false },
                    onAddMediaItemsToQueue = {},
                    onAddMediaItemsToFavorites = {},
                    onOpenBatchPlaylistPicker = {},
                    preferredCurrentPath = "",
                    onTogglePreferredCurrentPath = { _, _ -> },
                    onAddToPlaylist = {},
                    onDownloadOnlineTrack = { _, _ -> },
                    onManageTrackTags = {},
                    onRemoveTrack = {},
                    onDeleteTreeEntry = { _, _ -> },
                    onToggleCoverFromImage = {},
                    onPreviewImages = {},
                    onPreviewFile = {},
                    onSubtitleGenerationError = {},
                    onSubtitleGenerationUnavailable = {},
                    onSubtitleGenerationQueued = {},
                    showPortraitSimilarWorks = false,
                    portraitSimilarWorksContent = { Text("相似作品推荐区块") },
                    showDlsiteRecommendations = false,
                    isLoadingDlsiteRecommendations = false,
                    dlsiteRecommendations = DlsiteRecommendations(
                        alsoBoughtWorks = listOf(
                            DlsiteRecommendedWork(rjCode = "RJ01554999", title = "不应展示", coverUrl = "")
                        )
                    )
                )
            }
        }

        composeRule.onNodeWithText("本地头部").assertIsDisplayed()
        composeRule.onNode(hasText("相似作品推荐区块")).assertDoesNotExist()
        composeRule.onNode(hasText("购买了此作品的人也购买了这些作品")).assertDoesNotExist()
        composeRule.onNode(hasText("不应展示")).assertDoesNotExist()
    }
}
