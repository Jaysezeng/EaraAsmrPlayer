package com.asmr.player.ui.player

import android.os.Bundle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.asmr.player.data.lyrics.EXTRA_ALBUM_WORK_ID
import com.asmr.player.data.settings.LyricsPageSettings
import com.asmr.player.data.settings.PlayerBackgroundMode
import com.asmr.player.ui.createEaraComposeRule
import com.asmr.player.ui.theme.AsmrPlayerTheme
import com.asmr.player.ui.theme.AsmrTheme
import com.asmr.player.ui.theme.LocalAsmrColorScheme
import com.asmr.player.ui.theme.ThemeMode
import com.asmr.player.util.SubtitleEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = com.asmr.player.LocalizedTestApplication::class, sdk = [28], qualifiers = "w500dp-h900dp-mdpi")
class PlayerSupportingTextTest {
    @get:Rule
    val compose = createEaraComposeRule()

    @Test
    fun noLyricsText_usesSameNeutralColorInPreviewAndExpandedLayouts() {
        val surfaceCase = mutableStateOf(surfaceCases.first())
        val expanded = mutableStateOf(false)
        compose.setContent {
            PlayerTextTheme(surfaceCase.value) {
                val colors = rememberLyricReadableColors(accentColor = AsmrTheme.colorScheme.primary)
                Box(modifier = Modifier.fillMaxWidth().height(240.dp)) {
                    if (expanded.value) {
                        NowPlayingLyricsSurface(
                            isLandscape = false,
                            playbackPositionMs = 0L,
                            lyrics = emptyList(),
                            lyricColors = colors,
                            spectrumColor = Color.Magenta,
                            lyricsPageSettings = LyricsPageSettings(),
                            onSeekTo = {},
                        )
                    } else {
                        NowPlayingLyricsPreview(
                            lyrics = emptyList(),
                            currentPosition = 0L,
                            onOpenLyrics = {},
                            colors = colors,
                            emptyText = "暂无歌词",
                        )
                    }
                }
            }
        }

        surfaceCases.forEach { case ->
            listOf(false, true).forEach { useExpandedLayout ->
                compose.runOnIdle {
                    surfaceCase.value = case
                    expanded.value = useExpandedLayout
                }
                assertTextColor("暂无歌词", case.expectedTextColor)
            }
        }
    }

    @Test
    fun progressTimes_followActualSurfaceModeInsteadOfGlobalThemeOrAccent() {
        val surfaceCase = mutableStateOf(surfaceCases.first())
        compose.setContent {
            PlayerTextTheme(surfaceCase.value) {
                PlayerProgress(
                    positionMs = 5_000L,
                    durationMs = 20_000L,
                    sliceUiState = SliceUiState(),
                    onSeekTo = {},
                    onScrubbingChanged = {},
                    onSelectSlice = {},
                    onLongPressSlice = {},
                    onUpdateSliceRange = { _, _, _ -> },
                    activeColor = Color.Magenta,
                    inactiveColor = Color.Green,
                )
            }
        }

        surfaceCases.forEach { case ->
            compose.runOnIdle { surfaceCase.value = case }
            assertTextColor("00:05", case.expectedTextColor)
            assertTextColor("00:20", case.expectedTextColor)
        }
    }

    @Test
    fun lyricsSurface_singleClickOnLyricLineDirectlySeeksAndPlays() {
        var timelinePlayTarget: Long? = null
        var seekTarget: Long? = null
        compose.setContent {
            PlayerTextTheme(surfaceCases.first()) {
                val colors = rememberLyricReadableColors(accentColor = AsmrTheme.colorScheme.primary)
                Box(modifier = Modifier.fillMaxWidth().height(420.dp)) {
                    NowPlayingLyricsSurface(
                        isLandscape = false,
                        playbackPositionMs = 0L,
                        lyrics = listOf(
                            SubtitleEntry(startMs = 0L, endMs = 5_000L, text = "第一句测试歌词"),
                            SubtitleEntry(startMs = 5_000L, endMs = 10_000L, text = "第二句测试歌词"),
                        ),
                        lyricColors = colors,
                        spectrumColor = Color.Magenta,
                        lyricsPageSettings = LyricsPageSettings(),
                        onSeekTo = { seekTarget = it },
                        onTimelinePlay = { timelinePlayTarget = it },
                    )
                }
            }
        }

        compose.onNodeWithText("第二句测试歌词").performClick()
        assertEquals("单点某行字幕应直接跳转并播放到该行起始时间", 5_000L, timelinePlayTarget)
        assertEquals(null, seekTarget)
    }

    @Test
    fun emptyLyricsSurface_addButtonAddsLyrics() {
        var addCount = 0
        compose.setContent {
            PlayerTextTheme(surfaceCases.first()) {
                val colors = rememberLyricReadableColors(accentColor = AsmrTheme.colorScheme.primary)
                Box(modifier = Modifier.fillMaxWidth().height(320.dp)) {
                    NowPlayingLyricsSurface(
                        isLandscape = false,
                        playbackPositionMs = 0L,
                        lyrics = emptyList(),
                        lyricColors = colors,
                        spectrumColor = Color.Magenta,
                        lyricsPageSettings = LyricsPageSettings(),
                        onSeekTo = {},
                        onAddLyrics = { addCount++ },
                    )
                }
            }
        }

        compose.onNodeWithText("添加歌词").performClick()
        assertEquals("点击添加歌词按钮应触发添加回调", 1, addCount)
    }

    @Test
    fun miniPlayerProgressScrubber_tapAndDragSeekToTargetPosition() {
        val currentPositionMs = mutableStateOf(10_000L)
        val scrubbing = mutableStateOf(false)
        var lastStartMs: Long? = null
        var lastChangeMs: Long? = null
        var lastEndMs: Long? = null

        compose.setContent {
            AsmrPlayerTheme {
                MiniPlayerProgressScrubber(
                    positionMs = currentPositionMs.value,
                    durationMs = 100_000L,
                    isScrubbing = scrubbing.value,
                    activeColor = AsmrTheme.colorScheme.primary,
                    inactiveColor = AsmrTheme.colorScheme.primary.copy(alpha = 0.16f),
                    timeColor = AsmrTheme.colorScheme.textSecondary,
                    scrubbingTimeColor = AsmrTheme.colorScheme.primary,
                    onScrubStart = {
                        scrubbing.value = true
                        currentPositionMs.value = it
                        lastStartMs = it
                    },
                    onScrubChange = {
                        currentPositionMs.value = it
                        lastChangeMs = it
                    },
                    onScrubEnd = {
                        scrubbing.value = false
                        currentPositionMs.value = it
                        lastEndMs = it
                    },
                    onScrubCancel = { scrubbing.value = false },
                    modifier = Modifier.fillMaxWidth().height(24.dp)
                )
            }
        }

        compose.onNodeWithText("00:10").assertIsDisplayed()
        compose.onNodeWithText("01:40").assertIsDisplayed()

        // Drag from ~25% to ~75% of the scrubber track
        compose.onNodeWithTag(MiniPlayerProgressScrubberTag).performTouchInput {
            down(Offset(width * 0.25f, centerY))
            moveTo(Offset(width * 0.75f, centerY))
            up()
        }

        compose.runOnIdle {
            assertTrue("按下起点应接近 25s，实际=$lastStartMs", (lastStartMs ?: -1L) in 22_000L..28_000L)
            assertTrue("拖动位置应接近 75s，实际=$lastChangeMs", (lastChangeMs ?: -1L) in 72_000L..78_000L)
            assertTrue("松手提交位置应接近 75s，实际=$lastEndMs", (lastEndMs ?: -1L) in 72_000L..78_000L)
            assertEquals(false, scrubbing.value)
        }
        compose.onNodeWithText("01:15").assertIsDisplayed()
    }

    @Test
    fun miniPlayerProgressScrubber_ignoresTouchWhenDurationUnknown() {
        var seekCalls = 0
        compose.setContent {
            AsmrPlayerTheme {
                MiniPlayerProgressScrubber(
                    positionMs = 0L,
                    durationMs = 0L,
                    isScrubbing = false,
                    activeColor = AsmrTheme.colorScheme.primary,
                    inactiveColor = AsmrTheme.colorScheme.primary.copy(alpha = 0.16f),
                    timeColor = AsmrTheme.colorScheme.textSecondary,
                    scrubbingTimeColor = AsmrTheme.colorScheme.primary,
                    onScrubStart = { seekCalls++ },
                    onScrubChange = { seekCalls++ },
                    onScrubEnd = { seekCalls++ },
                    onScrubCancel = {},
                    modifier = Modifier.fillMaxWidth().height(24.dp)
                )
            }
        }

        compose.onNodeWithText("--:--").assertIsDisplayed()
        compose.onNodeWithTag(MiniPlayerProgressScrubberTag).performTouchInput {
            down(center)
            up()
        }
        compose.runOnIdle {
            assertEquals("未知时长时不应触发进度跳转", 0, seekCalls)
        }
    }

    @Test
    fun extractNowPlayingAlbumTarget_resolvesLocalOnlineJapaneseAsmrAndFallback() {
        val localItem = MediaItem.Builder()
            .setMediaId("/storage/RJ01234567/01.mp3")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle("Track 01")
                    .setAlbumTitle("本地作品")
                    .setExtras(Bundle().apply {
                        putLong("album_id", 42L)
                        putString("rj_code", "rj01234567")
                    })
                    .build()
            )
            .build()
        val localTarget = extractNowPlayingAlbumTarget(localItem)
        assertNotNull(localTarget)
        assertEquals(42L, localTarget?.albumId)
        assertEquals("RJ01234567", localTarget?.rjCode)
        assertEquals("本地作品", localTarget?.title)

        val onlineJapaneseAsmrItem = MediaItem.Builder()
            .setMediaId("https://example.com/audio/01.mp3")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle("Track 01")
                    .setExtras(Bundle().apply {
                        putString(EXTRA_ALBUM_WORK_ID, "un987654")
                    })
                    .build()
            )
            .build()
        val jpTarget = extractNowPlayingAlbumTarget(onlineJapaneseAsmrItem)
        assertEquals(0L, jpTarget?.albumId)
        assertEquals("UN987654", jpTarget?.rjCode)

        val titleOnlyItem = MediaItem.Builder()
            .setMediaId("https://cdn.example.com/stream.mp3")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setAlbumTitle("[RJ654321] 测试作品")
                    .build()
            )
            .build()
        assertEquals("RJ654321", extractNowPlayingAlbumTarget(titleOnlyItem)?.rjCode)

        val plainUnknownItem = MediaItem.Builder()
            .setMediaId("https://cdn.example.com/random.mp3")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("无番号音频").build())
            .build()
        assertNull(extractNowPlayingAlbumTarget(plainUnknownItem))
        assertEquals(77L, extractNowPlayingAlbumTarget(plainUnknownItem, fallbackAlbumId = 77L)?.albumId)
    }

    @Test
    fun playerSurfaceHeader_showsAlbumDetailEntryInPlayerAndLyricsModes() {
        val showTitle = mutableStateOf(false)
        val hasTarget = mutableStateOf(true)
        var openCount = 0

        compose.setContent {
            AsmrPlayerTheme {
                PlayerSurfaceHeader(
                    title = "测试曲目",
                    isLandscape = false,
                    onNavigateUp = {},
                    onShowSleepTimer = {},
                    onShowQueue = {},
                    onOpenAlbumDetail = if (hasTarget.value) {
                        { openCount++ }
                    } else {
                        null
                    },
                    navigationEnabled = true,
                    showTitle = showTitle.value
                )
            }
        }

        // Player mode shows explicit "作品详情" pill button
        compose.onNodeWithText("作品详情").assertIsDisplayed().performClick()
        assertEquals(1, openCount)

        // Lyrics mode keeps compact icon button with same testTag
        compose.runOnIdle { showTitle.value = true }
        compose.onNodeWithTag(NowPlayingOpenAlbumDetailTag).assertIsDisplayed().performClick()
        assertEquals(2, openCount)

        // Hidden when no album target exists
        compose.runOnIdle { hasTarget.value = false }
        compose.onNodeWithTag(NowPlayingOpenAlbumDetailTag).assertDoesNotExist()
    }

    private fun assertTextColor(text: String, expected: Color) {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals("$text 应使用不透明中性色", expected, layouts.single().layoutInput.style.color)
    }

    @Composable
    private fun PlayerTextTheme(case: SurfaceCase, content: @Composable () -> Unit) {
        AsmrPlayerTheme(mode = case.globalMode) {
            val base = AsmrTheme.colorScheme.copy(
                primary = case.primary,
                onPrimary = case.onPrimary,
                textSecondary = Color.Magenta,
                textTertiary = Color.Green,
            )
            val surface = playerSurfaceColors(base, case.backgroundMode, coverEnabled = false)
            CompositionLocalProvider(LocalAsmrColorScheme provides surface, content = content)
        }
    }

    private data class SurfaceCase(
        val globalMode: ThemeMode,
        val backgroundMode: PlayerBackgroundMode,
        val primary: Color,
        val onPrimary: Color,
        val expectedTextColor: Color,
    )

    private val surfaceCases = listOf(
        SurfaceCase(ThemeMode.Light, PlayerBackgroundMode.Solid, Color.Magenta, Color.White, Color.Black),
        SurfaceCase(ThemeMode.Dark, PlayerBackgroundMode.Solid, Color.Blue, Color.White, Color.White),
        SurfaceCase(ThemeMode.Light, PlayerBackgroundMode.Flowing, Color.Red, Color.Black, Color.White),
        SurfaceCase(ThemeMode.Dark, PlayerBackgroundMode.Theme, Color(0xFF29B6F6), Color.Black, Color.Black),
    )
}
