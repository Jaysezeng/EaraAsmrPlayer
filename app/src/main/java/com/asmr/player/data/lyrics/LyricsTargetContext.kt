package com.asmr.player.data.lyrics

import androidx.media3.common.MediaItem
import com.asmr.player.util.AlbumWorkNo
import com.asmr.player.util.RemoteSubtitleSource
import com.asmr.player.util.decodeRemoteSubtitleSources
import com.asmr.player.util.TrackKeyNormalizer

const val EXTRA_ALBUM_WORK_ID = "album_work_id"
const val EXTRA_LYRICS_RELATIVE_PATH_NO_EXT = "lyrics_relative_path_no_ext"
const val EXTRA_TRACK_GROUP = "track_group"
const val EXTRA_REMOTE_SUBTITLE_SOURCES_JSON = "remote_subtitle_sources_json"

data class LyricsTargetContext(
    val mediaId: String,
    val title: String,
    val group: String,
    val exactTargetKey: String,
    val fallbackTargetKey: String,
    val canonicalMediaId: String,
    val trackId: Long,
    val albumId: Long,
    val albumIdentity: String,
    val relativePathNoExt: String,
    val remoteSubtitleSources: List<RemoteSubtitleSource> = emptyList(),
    val albumTitle: String = "",
    val rawRelativePathNoExt: String = "",
    val durationMs: Long? = null
) {
    fun extractWorkCodes(extraHints: List<String> = emptyList()): List<String> {
        val candidates = buildList {
            add(albumIdentity)
            addAll(extraHints)
            add(albumTitle)
            add(mediaId)
        }
        return candidates.asSequence()
            .mapNotNull { raw ->
                val trimmed = raw.trim()
                if (trimmed.isBlank()) return@mapNotNull null
                AlbumWorkNo.normalizeWorkNo(trimmed, minimumDigits = 6)
                    .ifBlank { AlbumWorkNo.extractWorkNo(trimmed) }
                    .takeIf { it.isNotBlank() }
            }
            .distinct()
            .toList()
    }
}

fun lyricsTargetContextFromMediaItem(item: MediaItem?): LyricsTargetContext? {
    item ?: return null
    val mediaId = item.mediaId.trim()
    if (mediaId.isBlank()) return null

    val extras = item.mediaMetadata.extras
    val title = item.mediaMetadata.title?.toString().orEmpty().trim()
    val albumTitle = item.mediaMetadata.albumTitle?.toString().orEmpty().trim()
    val group = extras?.getString(EXTRA_TRACK_GROUP).orEmpty()
    val trackId = extras?.getLong("track_id") ?: 0L
    val albumId = extras?.getLong("album_id") ?: 0L
    val rjCode = extras?.getString("rj_code").orEmpty()
    val workId = extras?.getString(EXTRA_ALBUM_WORK_ID).orEmpty()
    val albumIdentity = rjCode.trim().ifBlank { workId.trim() }
    val relativePathNoExt = extras?.getString(EXTRA_LYRICS_RELATIVE_PATH_NO_EXT).orEmpty()
    val remoteSubtitleSources = decodeRemoteSubtitleSources(extras?.getString(EXTRA_REMOTE_SUBTITLE_SOURCES_JSON))
    val durationMs = item.mediaMetadata.durationMs?.takeIf { it > 0L }
    return buildLyricsTargetContext(
        mediaId = mediaId,
        title = title,
        group = group,
        trackId = trackId,
        albumId = albumId,
        albumIdentity = albumIdentity,
        relativePathNoExt = relativePathNoExt,
        remoteSubtitleSources = remoteSubtitleSources,
        albumTitle = albumTitle,
        durationMs = durationMs
    )
}

fun deriveLyricsRelativePathNoExt(mediaPath: String, albumRoots: List<String>): String {
    val trimmed = mediaPath.trim()
    if (trimmed.isBlank()) return ""
    return albumRoots.asSequence()
        .mapNotNull { root -> TrackKeyNormalizer.tryRelativePathFromFilePath(trimmed, root) }
        .firstOrNull()
        .orEmpty()
}

private fun buildLyricsTargetContext(
    mediaId: String,
    title: String,
    group: String,
    trackId: Long,
    albumId: Long,
    albumIdentity: String,
    relativePathNoExt: String,
    remoteSubtitleSources: List<RemoteSubtitleSource>,
    albumTitle: String = "",
    durationMs: Long? = null
): LyricsTargetContext {
    val normalizedRelativePath = TrackKeyNormalizer.normalizeRelativePath(relativePathNoExt)
    val exactTargetKey = buildExactTargetKey(
        albumIdentity = albumIdentity,
        relativePathNoExt = normalizedRelativePath,
        title = title,
        group = group,
        mediaId = mediaId
    )
    val fallbackTargetKey = buildFallbackTargetKey(
        albumIdentity = albumIdentity,
        title = title,
        group = group,
        mediaId = mediaId
    )
    return LyricsTargetContext(
        mediaId = mediaId,
        title = title,
        group = group,
        exactTargetKey = exactTargetKey,
        fallbackTargetKey = fallbackTargetKey,
        canonicalMediaId = buildCanonicalMediaId(
            mediaId = mediaId,
            albumIdentity = albumIdentity,
            relativePathNoExt = normalizedRelativePath,
            title = title,
            group = group
        ),
        trackId = trackId,
        albumId = albumId,
        albumIdentity = normalizeAlbumIdentity(albumIdentity),
        relativePathNoExt = normalizedRelativePath,
        remoteSubtitleSources = remoteSubtitleSources,
        albumTitle = albumTitle,
        rawRelativePathNoExt = relativePathNoExt.trim(),
        durationMs = durationMs
    )
}

private fun buildCanonicalMediaId(
    mediaId: String,
    albumIdentity: String,
    relativePathNoExt: String,
    title: String,
    group: String
): String {
    val identity = normalizeAlbumIdentity(albumIdentity)
    return when {
        identity.isNotBlank() && relativePathNoExt.isNotBlank() -> "album_rel\u0000$identity\u0000$relativePathNoExt"
        identity.isNotBlank() -> "album_name\u0000$identity\u0000${TrackKeyNormalizer.buildKey(title, group, null)}"
        else -> mediaId.trim()
    }
}

private fun buildExactTargetKey(
    albumIdentity: String,
    relativePathNoExt: String,
    title: String,
    group: String,
    mediaId: String
): String {
    val identity = normalizeAlbumIdentity(albumIdentity)
    return when {
        identity.isNotBlank() && relativePathNoExt.isNotBlank() -> "album_rel\u0000$identity\u0000$relativePathNoExt"
        identity.isNotBlank() -> "album_name\u0000$identity\u0000${TrackKeyNormalizer.buildKey(title, group, null)}"
        else -> "media\u0000${mediaId.trim()}"
    }
}

private fun buildFallbackTargetKey(
    albumIdentity: String,
    title: String,
    group: String,
    mediaId: String
): String {
    val identity = normalizeAlbumIdentity(albumIdentity)
    return when {
        identity.isNotBlank() -> "album_name\u0000$identity\u0000${TrackKeyNormalizer.buildKey(title, group, null)}"
        else -> "media\u0000${mediaId.trim()}"
    }
}

private fun normalizeAlbumIdentity(value: String): String {
    return value.trim().uppercase()
}
