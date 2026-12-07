package com.asmr.player.data.lyrics

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.media3.common.MediaItem
import androidx.room.Room
import com.asmr.player.data.local.db.AppDatabase
import com.asmr.player.data.local.db.entities.AlbumEntity
import com.asmr.player.data.local.db.entities.TrackEntity
import com.asmr.player.data.remote.download.DownloadDestination
import com.asmr.player.data.remote.download.DownloadStorageGateway
import com.asmr.player.playback.MediaItemFactory
import com.asmr.player.playback.PlaybackQueueRestorer
import com.asmr.player.playback.PlaybackStateStore
import com.asmr.player.playback.PersistedPlaybackQueueItem
import com.asmr.player.playback.PersistedPlaybackState
import com.asmr.player.util.ChapterMediaReference
import com.asmr.player.util.OnlineLyricsStore
import com.asmr.player.util.RemoteSubtitleSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(application = com.asmr.player.LocalizedTestApplication::class, sdk = [34])
class OnlineLocalSubtitleDiscoveryTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val context get() = RuntimeEnvironment.getApplication()
    private val databaseName = File.createTempFile("online-local-subtitles-", ".db").absolutePath
    private lateinit var downloadRoot: File
    private lateinit var db: AppDatabase
    private lateinit var storage: DownloadStorageGateway
    private lateinit var resolver: DownloadDirectorySubtitleResolver

    @Before
    fun setUp() {
        OnlineLyricsStore.clear()
        downloadRoot = temporaryFolder.newFolder("downloads")
        db = Room.databaseBuilder(context, AppDatabase::class.java, databaseName)
            .allowMainThreadQueries()
            .build()
        storage = DownloadStorageGateway(context)
        resolver = DownloadDirectorySubtitleResolver(
            destinationProvider = { DownloadDestination.Default(root = downloadRoot.absolutePath) },
            storage = storage,
        )
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(databaseName)
        OnlineLyricsStore.clear()
    }

    @Test
    fun onlineStream_discoversDirectLrcSrtVttInRjFolderAndSubfoldersWithoutAudioFiles() = runBlocking {
        val workDir = File(downloadRoot, "rj123456").apply { mkdirs() }
        File(workDir, "01_おやすみ.lrc").writeText("[00:01.00]晚安第一轨", Charsets.UTF_8)
        File(workDir, "Disc2/02_耳かき.srt").apply {
            parentFile?.mkdirs()
            writeText("1\n00:00:02,000 --> 00:00:05,000\n第二轨SRT字幕\n", Charsets.UTF_8)
        }
        File(workDir, "subs/03_仕上げ.wav.vtt").apply {
            parentFile?.mkdirs()
            writeText("WEBVTT\n\n00:00:03.000 --> 00:00:06.000 align:start\n第三轨VTT字幕\n", Charsets.UTF_8)
        }

        val loader = newLoader(failOnNetwork = true)

        val track1 = onlineMediaItem(
            url = "https://api.asmr.one/api/media/stream/123456/0",
            title = "01_おやすみ",
            rjCode = "RJ123456",
            relativePathNoExt = "MP3/01_おやすみ",
        )
        val track2 = onlineMediaItem(
            url = "https://api.asmr.one/api/media/stream/123456/1",
            title = "02_耳かき",
            rjCode = "RJ123456",
            relativePathNoExt = "MP3/Disc2/02_耳かき",
        )
        val track3 = onlineMediaItem(
            url = "https://api.asmr.one/api/media/stream/123456/2",
            title = "03_仕上げ",
            rjCode = "RJ123456",
            relativePathNoExt = "MP3/03_仕上げ",
        )

        assertEquals(listOf("晚安第一轨"), loader.load(track1).lyrics.map { it.text })
        assertEquals(listOf("第二轨SRT字幕"), loader.load(track2).lyrics.map { it.text })
        val result3 = loader.load(track3)
        assertEquals(listOf("第三轨VTT字幕"), result3.lyrics.map { it.text })
        assertEquals(6000L, result3.lyrics.single().endMs)
    }

    @Test
    fun folderResolution_matchesTitledAndZeroPaddedRjFoldersWithoutFalseMatches() = runBlocking {
        File(downloadRoot, "[RJ123456] 作品标题/01_intro.lrc").apply {
            parentFile?.mkdirs()
            writeText("[00:00.50]标题文件夹字幕", Charsets.UTF_8)
        }
        File(downloadRoot, "RJ00654321/01_zero.lrc").apply {
            parentFile?.mkdirs()
            writeText("[00:00.50]补零目录字幕", Charsets.UTF_8)
        }
        File(downloadRoot, "RJ01654321/01_zero.lrc").apply {
            parentFile?.mkdirs()
            writeText("[00:00.50]不同编号不应匹配", Charsets.UTF_8)
        }

        val titledItem = onlineMediaItem(
            url = "https://api.asmr.one/stream/1",
            title = "01_intro",
            rjCode = "RJ123456",
            relativePathNoExt = "01_intro",
        )
        val zeroPaddedItem = onlineMediaItem(
            url = "https://api.asmr.one/stream/2",
            title = "01_zero",
            rjCode = "RJ654321",
            relativePathNoExt = "01_zero",
        )
        val nonMatchingItem = onlineMediaItem(
            url = "https://api.asmr.one/stream/3",
            title = "01_zero",
            rjCode = "RJ999999",
            relativePathNoExt = "01_zero",
        )

        val loader = newLoader(failOnNetwork = true)
        assertEquals(listOf("标题文件夹字幕"), loader.load(titledItem).lyrics.map { it.text })
        assertEquals(listOf("补零目录字幕"), loader.load(zeroPaddedItem).lyrics.map { it.text })
        assertTrue(loader.load(nonMatchingItem).lyrics.isEmpty())
    }

    @Test
    fun zipArchive_loadsShiftJisAndNestedZipsAndIgnoresMacOsAppleDoubleJunk() = runBlocking {
        val workDir = File(downloadRoot, "RJ222222").apply { mkdirs() }
        val sjis = Charset.forName("MS932")
        val nestedZipBytes = buildZipBytes(
            charset = Charsets.UTF_8,
            entries = mapOf(
                "__MACOSX/._02_nested.lrc" to byteArrayOf(0x00, 0x05, 0x16, 0x07),
                "Disc1/02_nested.vtt" to "WEBVTT\n\n00:00:01.000 --> 00:00:03.000\n嵌套压缩包字幕\n".toByteArray(Charsets.UTF_8),
            )
        )
        writeZipFile(
            target = File(workDir, "RJ222222_subtitles.zip"),
            charset = sjis,
            entries = mapOf(
                "__MACOSX/._01_耳かき.lrc" to byteArrayOf(0x00, 0x05, 0x16, 0x07),
                "RJ222222/Disc1/01_耳かき.lrc" to "[00:01.00]おやすみなさい、耳かきですよ".toByteArray(sjis),
                "03_root_in_zip.lrc" to "[00:01.00]压缩包根目录字幕".toByteArray(Charsets.UTF_8),
                "inner_pack.zip" to nestedZipBytes,
            )
        )

        val loader = newLoader(failOnNetwork = true)
        val sjisItem = onlineMediaItem(
            url = "https://api.asmr.one/stream/222/1",
            title = "01_耳かき",
            rjCode = "RJ222222",
            relativePathNoExt = "WAV/Disc1/01_耳かき",
        )
        val nestedItem = onlineMediaItem(
            url = "https://api.asmr.one/stream/222/2",
            title = "02_nested",
            rjCode = "RJ222222",
            relativePathNoExt = "WAV/Disc1/02_nested",
        )
        val rootInZipItem = onlineMediaItem(
            url = "https://api.asmr.one/stream/222/3",
            title = "03_root_in_zip",
            rjCode = "RJ222222",
            relativePathNoExt = "WAV/03_root_in_zip",
        )

        assertEquals(listOf("おやすみなさい、耳かきですよ"), loader.load(sjisItem).lyrics.map { it.text })
        assertEquals(listOf("嵌套压缩包字幕"), loader.load(nestedItem).lyrics.map { it.text })
        assertEquals(listOf("压缩包根目录字幕"), loader.load(rootInZipItem).lyrics.map { it.text })
    }

    @Test
    fun priority_manualBindingBeatsLocalDownloadDirWhichBeatsBuiltInOnlineSubtitle() = runBlocking {
        val workDir = File(downloadRoot, "RJ333333").apply { mkdirs() }
        File(workDir, "01_track.lrc").writeText("[00:01.00]本地下载目录中文字幕", Charsets.UTF_8)
        val manualFile = temporaryFolder.newFile("manual_override.lrc").apply {
            writeText("[00:01.00]手动绑定字幕", Charsets.UTF_8)
        }

        val networkHits = mutableListOf<String>()
        val loader = newLoader(
            failOnNetwork = false,
            remoteBody = "[00:01.00]在线内置字幕",
            onRequest = { networkHits += it },
        )
        val item = onlineMediaItem(
            url = "https://api.asmr.one/stream/333/1",
            title = "01_track",
            rjCode = "RJ333333",
            relativePathNoExt = "MP3/01_track",
            remoteSubtitles = listOf(RemoteSubtitleSource("https://api.asmr.one/sub/333/1.vtt", "ja", "vtt")),
        )

        // High-confidence local folder subtitle overrides built-in online subtitle without network access.
        assertEquals(listOf("本地下载目录中文字幕"), loader.load(item).lyrics.map { it.text })
        assertTrue(networkHits.isEmpty())

        // Manual explicit binding overrides local download-dir subtitle.
        val target = lyricsTargetContextFromMediaItem(item)!!
        ManualLyricsSourceRepository(db.manualLyricsSourceDao(), context).upsert(target, manualFile.absolutePath)
        assertEquals(listOf("手动绑定字幕"), loader.load(item).lyrics.map { it.text })
    }

    @Test
    fun trackNumberFallback_doesNotOverrideBuiltInOnlineSubtitlesButWorksWhenOnlineHasNone() = runBlocking {
        val workDir = File(downloadRoot, "RJ444444").apply { mkdirs() }
        File(workDir, "01_中文翻译标题.lrc").writeText("[00:01.00]序号回退本地字幕", Charsets.UTF_8)

        val loader = newLoader(failOnNetwork = false, remoteBody = "[00:01.00]在线精确内置字幕")

        val itemWithRemote = onlineMediaItem(
            url = "https://api.asmr.one/stream/444/1",
            title = "01_日本語タイトル",
            rjCode = "RJ444444",
            relativePathNoExt = "MP3/01_日本語タイトル",
            remoteSubtitles = listOf(RemoteSubtitleSource("https://api.asmr.one/sub/444/1.lrc", "ja", "lrc")),
        )
        val itemWithoutRemote = onlineMediaItem(
            url = "https://api.asmr.one/stream/444/2",
            title = "01_日本語タイトル",
            rjCode = "RJ444444",
            relativePathNoExt = "MP3/01_日本語タイトル",
        )

        // Built-in online subtitle wins over low-confidence track-number-only local fallback.
        assertEquals(listOf("在线精确内置字幕"), loader.load(itemWithRemote).lyrics.map { it.text })
        // When online has no built-in subtitle, track-number fallback loads the local Chinese subtitle.
        assertEquals(listOf("序号回退本地字幕"), loader.load(itemWithoutRemote).lyrics.map { it.text })
    }

    @Test
    fun japaneseAsmrChapterAndUndWorkCode_discoversLocalSubtitleFromDownloadFolder() = runBlocking {
        File(downloadRoot, "UND555555/01_chapter.lrc").apply {
            parentFile?.mkdirs()
            writeText("[00:02.00]JapanASMR本地字幕", Charsets.UTF_8)
        }
        val chapterRef = ChapterMediaReference(
            streamUrl = "https://cdn.japaneseasmr.example/master.m3u8",
            startMs = 0L,
            endMs = 120_000L,
            downloadUrl = null,
            fileName = "01_chapter.mp3",
            useHlsDownload = true,
        ).encode()
        val item = MediaItemFactory.fromDetails(
            mediaId = chapterRef,
            uri = chapterRef,
            title = "Track 1",
            albumWorkId = "UND555555",
            trackGroup = "japaneseasmr.com",
        )

        val loader = newLoader(failOnNetwork = true)
        assertEquals(listOf("JapanASMR本地字幕"), loader.load(item).lyrics.map { it.text })
    }

    @Test
    fun savedOnlineTrackInDatabase_loadsLocalDownloadDirectorySubtitle() = runBlocking {
        File(downloadRoot, "RJ666666/01_saved.lrc").apply {
            parentFile?.mkdirs()
            writeText("[00:01.00]已保存线上音轨的本地字幕", Charsets.UTF_8)
        }
        val albumId = db.albumDao().insertAlbum(
            AlbumEntity(
                title = "线上保存专辑",
                path = "web://asmr.one/RJ666666",
                workId = "RJ666666",
                rjCode = "RJ666666",
            )
        )
        val trackUrl = "https://api.asmr.one/stream/666/01_saved.mp3"
        val trackId = db.trackDao().insertTrack(
            TrackEntity(
                albumId = albumId,
                title = "01_saved",
                path = trackUrl,
                duration = 180.0,
            )
        )
        val item = MediaItemFactory.fromDetails(
            mediaId = trackUrl,
            uri = trackUrl,
            title = "01_saved",
            albumId = albumId,
            trackId = trackId,
            rjCode = "RJ666666",
        )

        val loader = newLoader(failOnNetwork = true)
        assertEquals(listOf("已保存线上音轨的本地字幕"), loader.load(item).lyrics.map { it.text })
    }

    @Test
    fun durationTieBreaker_selectsMatchingSeVariantWhenSameFilenameExistsInTwoFolders() = runBlocking {
        File(downloadRoot, "RJ777777/SE版/01_track.lrc").apply {
            parentFile?.mkdirs()
            writeText("[00:01.00]SE版本字幕\n[05:50.00]SE结尾", Charsets.UTF_8)
        }
        File(downloadRoot, "RJ777777/无SE版/01_track.lrc").apply {
            parentFile?.mkdirs()
            writeText("[00:01.00]无SE版本字幕\n[03:00.00]无SE结尾", Charsets.UTF_8)
        }

        val shortNoSeItem = onlineMediaItem(
            url = "https://api.asmr.one/stream/777/1",
            title = "01_track",
            rjCode = "RJ777777",
            relativePathNoExt = "01_track",
            durationSeconds = 185.0, // 3m05s -> SE version ends at 5m50s (> +5s overflow), 无SE version fits!
        )

        val loader = newLoader(failOnNetwork = true)
        assertEquals(listOf("无SE版本字幕", "无SE结尾"), loader.load(shortNoSeItem).lyrics.map { it.text })
    }

    @Test
    fun safDocumentTreeWithoutPermissionAndMissingRoot_returnEmptyGracefully() = runBlocking {
        val safResolver = DownloadDirectorySubtitleResolver(
            destinationProvider = {
                DownloadDestination.DocumentTree(
                    root = "content://com.android.externalstorage.documents/tree/primary%3ADownload",
                    label = "Download",
                )
            },
            storage = storage,
        )
        val missingDirResolver = DownloadDirectorySubtitleResolver(
            destinationProvider = {
                DownloadDestination.Default(root = File(downloadRoot, "does_not_exist").absolutePath)
            },
            storage = storage,
        )
        val target = lyricsTargetContextFromMediaItem(
            onlineMediaItem(
                url = "https://api.asmr.one/stream/888/1",
                title = "01_track",
                rjCode = "RJ888888",
                relativePathNoExt = "01_track",
            )
        )!!

        assertNull(safResolver.resolve(target))
        assertNull(missingDirResolver.resolve(target))
    }

    @Test
    fun queueRestore_preservesWorkIdGroupAndRelativePathForLocalSubtitleMatching() = runBlocking {
        File(downloadRoot, "RJ999999/Disc1/01_restored.lrc").apply {
            parentFile?.mkdirs()
            writeText("[00:01.00]恢复队列后的本地字幕", Charsets.UTF_8)
        }
        val stateStore = PlaybackStateStore(TestInMemoryPreferencesDataStore())
        stateStore.save(
            PersistedPlaybackState(
                queue = listOf(
                    PersistedPlaybackQueueItem(
                        mediaId = "https://api.asmr.one/stream/999/1",
                        uri = "https://api.asmr.one/stream/999/1",
                        mimeType = "audio/mpeg",
                        title = "01_restored",
                        artist = "CV",
                        albumTitle = "Album",
                        artworkUri = null,
                        albumId = null,
                        trackId = null,
                        rjCode = "RJ999999",
                        albumWorkId = "RJ999999",
                        trackGroup = "Disc1",
                        lyricsRelativePathNoExt = "MP3/Disc1/01_restored",
                    )
                ),
                currentIndex = 0,
                positionMs = 0L,
                playWhenReady = false,
                repeatMode = 0,
                shuffleEnabled = false,
                speed = 1f,
                pitch = 1f,
                savedAtEpochMs = 1L,
            )
        )
        val restorer = PlaybackQueueRestorer(context, db.trackDao(), db.albumDao(), stateStore)
        val restored = restorer.restore()
        assertNotNull(restored)
        val restoredItem = restored!!.items.single()
        val target = lyricsTargetContextFromMediaItem(restoredItem)!!
        assertEquals("RJ999999", target.albumIdentity)
        assertEquals("Disc1", target.group)
        assertEquals("MP3/Disc1/01_restored", target.rawRelativePathNoExt)
        assertFalse(target.relativePathNoExt.isBlank())

        val loader = newLoader(failOnNetwork = true)
        assertEquals(listOf("恢复队列后的本地字幕"), loader.load(restoredItem).lyrics.map { it.text })
    }

    private fun newLoader(
        failOnNetwork: Boolean,
        remoteBody: String = "",
        onRequest: (String) -> Unit = {},
    ): LyricsLoader {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val url = chain.request().url.toString()
            onRequest(url)
            if (failOnNetwork) error("Unexpected network call to $url")
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(remoteBody.toResponseBody())
                .build()
        }.build()
        return LyricsLoader(
            database = db,
            trackDao = db.trackDao(),
            albumDao = db.albumDao(),
            remoteSubtitleSourceDao = db.remoteSubtitleSourceDao(),
            manualLyricsSourceRepository = ManualLyricsSourceRepository(db.manualLyricsSourceDao(), context),
            downloadDirectorySubtitleResolver = resolver,
            okHttpClient = client,
            context = context,
        )
    }

    private fun onlineMediaItem(
        url: String,
        title: String,
        rjCode: String,
        relativePathNoExt: String,
        remoteSubtitles: List<RemoteSubtitleSource> = emptyList(),
        durationSeconds: Double? = null,
    ): MediaItem {
        return MediaItemFactory.fromDetails(
            mediaId = url,
            uri = url,
            title = title,
            rjCode = rjCode,
            lyricsRelativePathNoExt = relativePathNoExt,
            remoteSubtitleSources = remoteSubtitles,
            durationSeconds = durationSeconds,
        )
    }

    private fun writeZipFile(target: File, charset: Charset, entries: Map<String, ByteArray>) {
        FileOutputStream(target).use { fos ->
            ZipOutputStream(fos, charset).use { zos ->
                entries.forEach { (name, bytes) ->
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(bytes)
                    zos.closeEntry()
                }
            }
        }
    }

    private fun buildZipBytes(charset: Charset, entries: Map<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos, charset).use { zos ->
            entries.forEach { (name, bytes) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    private class TestInMemoryPreferencesDataStore : DataStore<Preferences> {
        private val mutex = Mutex()
        private val state = MutableStateFlow(emptyPreferences())
        override val data = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            mutex.withLock {
                val updated = transform(state.value)
                state.value = updated
                updated
            }
    }
}
