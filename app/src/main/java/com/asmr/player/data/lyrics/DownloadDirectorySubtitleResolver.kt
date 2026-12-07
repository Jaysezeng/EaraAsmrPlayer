package com.asmr.player.data.lyrics

import com.asmr.player.data.remote.download.DownloadDestination
import com.asmr.player.data.remote.download.DownloadDestinationStore
import com.asmr.player.data.remote.download.DownloadStorageEntry
import com.asmr.player.data.remote.download.DownloadStorageGateway
import com.asmr.player.util.AlbumWorkNo
import com.asmr.player.util.ChapterMediaReference
import com.asmr.player.util.SubtitleEntry
import com.asmr.player.util.SubtitleMatchCandidate
import com.asmr.player.util.SubtitleMatchHit
import com.asmr.player.util.SubtitleMatchSupport
import com.asmr.player.util.SubtitleParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.URLDecoder
import java.nio.charset.Charset
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

internal data class LocalDownloadSubtitleResult(
    val entries: List<SubtitleEntry>,
    val isHighConfidence: Boolean
)

/**
 * Discovers and loads local subtitle files (`.lrc`, `.srt`, `.vtt`, and `.zip` archives containing them)
 * from the configured download directory `[下载路径/<RJ号>/]` for online streams, without requiring audio
 * files to be downloaded locally.
 */
@Singleton
class DownloadDirectorySubtitleResolver internal constructor(
    private val destinationProvider: suspend () -> DownloadDestination?,
    private val storage: DownloadStorageGateway,
) {
    @Inject
    constructor(
        destinationStore: DownloadDestinationStore,
        storage: DownloadStorageGateway,
    ) : this(
        destinationProvider = { destinationStore.current() },
        storage = storage,
    )

    internal suspend fun resolve(
        target: LyricsTargetContext,
        extraWorkHints: List<String> = emptyList(),
        extraWorkDirectories: List<String> = emptyList(),
    ): LocalDownloadSubtitleResult? = withContext(Dispatchers.IO) {
        val workCodes = target.extractWorkCodes(extraWorkHints)
        val fallbackFolderNames = if (workCodes.isEmpty()) {
            listOf(target.albumIdentity)
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
        } else {
            emptyList()
        }

        val queryPaths = buildQueryPaths(target)
        if (queryPaths.isEmpty()) return@withContext null

        val workDirs = resolveWorkDirectories(
            workCodes = workCodes,
            fallbackFolderNames = fallbackFolderNames,
            extraWorkDirectories = extraWorkDirectories,
        )
        if (workDirs.isEmpty()) return@withContext null

        val collected = collectSubtitleCandidates(workDirs, workCodes)
        if (collected.candidates.isEmpty()) return@withContext null

        selectBestSubtitle(
            queryPaths = queryPaths,
            candidates = collected.candidates,
            sourcesByRef = collected.sourcesByRef,
            audioDurationMs = target.durationMs,
            allowTrackNumberFallback = false,
        )?.let { return@withContext it }

        selectBestSubtitle(
            queryPaths = queryPaths,
            candidates = collected.candidates,
            sourcesByRef = collected.sourcesByRef,
            audioDurationMs = target.durationMs,
            allowTrackNumberFallback = true,
        )
    }

    internal suspend fun resolveWorkDirectories(
        workCodes: List<String>,
        fallbackFolderNames: List<String> = emptyList(),
        extraWorkDirectories: List<String> = emptyList(),
    ): List<String> {
        val destination = runCatching { destinationProvider() }.getOrNull()
        val matched = mutableListOf<Pair<Int, DownloadStorageEntry>>()

        if (destination != null && (workCodes.isNotEmpty() || fallbackFolderNames.isNotEmpty())) {
            val readable = when (destination) {
                is DownloadDestination.Default -> true
                is DownloadDestination.DocumentTree -> storage.hasPersistedReadPermission(destination.root)
            }
            if (readable) {
                val children = runCatching { storage.listChildren(destination.root) }.getOrDefault(emptyList())
                children.asSequence()
                    .filter { it.isDirectory }
                    .forEach { dir ->
                        val rank = rankWorkDirectoryName(dir.displayName, workCodes, fallbackFolderNames)
                        if (rank != null) {
                            matched += rank to dir
                        }
                    }
            }
        }

        val ordered = matched
            .sortedWith(compareBy<Pair<Int, DownloadStorageEntry>> { it.first }.thenBy { it.second.displayName.lowercase() })
            .map { it.second.reference }
            .toMutableList()

        extraWorkDirectories.forEach { rawDir ->
            val trimmed = rawDir.trim()
            if (trimmed.isBlank()) return@forEach
            val accessible = if (storage.isDocumentReference(trimmed)) {
                storage.exists(trimmed)
            } else {
                File(trimmed).isDirectory
            }
            if (accessible) {
                ordered += trimmed
            }
        }

        val seenIdentities = linkedSetOf<String>()
        return ordered.filter { ref ->
            seenIdentities.add(runCatching { storage.stableIdentity(ref) }.getOrDefault(ref))
        }
    }

    private fun collectSubtitleCandidates(
        workDirectories: List<String>,
        workCodes: List<String>,
    ): CollectedCandidates {
        val candidates = mutableListOf<SubtitleMatchCandidate>()
        val sourcesByRef = LinkedHashMap<String, SubtitleSource>()
        var refCounter = 0

        workDirectories.forEachIndexed { dirIndex, dirRef ->
            val entries = runCatching { storage.walk(dirRef) }.getOrDefault(emptyList())
            entries.forEach { entry ->
                if (entry.isDirectory) return@forEach
                val relPath = normalizeRelativePath(entry.relativePath)
                if (relPath.isBlank() || isIgnoredPath(relPath)) return@forEach

                val fileName = relPath.substringAfterLast('/')
                val ext = fileName.substringAfterLast('.', "").lowercase()
                when {
                    ext in SubtitleMatchSupport.SubtitleExtensions -> {
                        val ref = "dir:$dirIndex:${refCounter++}:${entry.reference}"
                        val candidate = SubtitleMatchSupport.inferCandidate(
                            relativePath = relPath,
                            sourceRef = ref,
                            isArchiveEntry = false,
                        ) ?: return@forEach
                        candidates += candidate
                        sourcesByRef[ref] = SubtitleSource.DirectFile(
                            reference = entry.reference,
                            extension = ext,
                        )
                    }
                    ext == "zip" -> {
                        val zipParentDir = relPath.substringBeforeLast('/', "")
                        val zipCandidates = scanZipArchive(
                            entry = entry,
                            zipParentDir = zipParentDir,
                            workCodes = workCodes,
                            refPrefix = "zip:$dirIndex:${refCounter++}",
                        )
                        zipCandidates.forEach { (candidate, source) ->
                            candidates += candidate
                            sourcesByRef[candidate.sourceRef] = source
                        }
                    }
                }
            }
        }

        return CollectedCandidates(candidates = candidates, sourcesByRef = sourcesByRef)
    }

    private fun scanZipArchive(
        entry: DownloadStorageEntry,
        zipParentDir: String,
        workCodes: List<String>,
        refPrefix: String,
    ): List<Pair<SubtitleMatchCandidate, SubtitleSource>> {
        return if (!storage.isDocumentReference(entry.reference)) {
            val file = File(entry.reference)
            if (!file.isFile) return emptyList()
            scanLocalZipFile(
                zipFile = file,
                zipParentDir = zipParentDir,
                workCodes = workCodes,
                refPrefix = refPrefix,
                depth = 0,
            )
        } else {
            if (entry.sizeBytes > MAX_SAF_ZIP_BYTES) return emptyList()
            val bytes = runCatching {
                storage.openInput(entry.reference).use { input ->
                    readCappedBytes(input, MAX_SAF_ZIP_BYTES)
                }
            }.getOrNull() ?: return emptyList()
            scanZipBytes(
                zipBytes = bytes,
                zipParentDir = zipParentDir,
                workCodes = workCodes,
                refPrefix = refPrefix,
                depth = 0,
            )
        }
    }

    private fun scanLocalZipFile(
        zipFile: File,
        zipParentDir: String,
        workCodes: List<String>,
        refPrefix: String,
        depth: Int,
    ): List<Pair<SubtitleMatchCandidate, SubtitleSource>> {
        val selectedCharset = selectBestZipFileCharset(zipFile)
        val out = mutableListOf<Pair<SubtitleMatchCandidate, SubtitleSource>>()
        var entryIndex = 0
        runCatching {
            openZipFile(zipFile, selectedCharset).use { archive ->
                val entries = archive.entries()
                var scanned = 0
                while (entries.hasMoreElements() && scanned < MAX_ZIP_ENTRIES_SCANNED) {
                    val zipEntry = entries.nextElement()
                    scanned += 1
                    if (zipEntry.isDirectory) continue
                    val normalizedEntry = normalizeRelativePath(zipEntry.name)
                    if (normalizedEntry.isBlank() || isIgnoredPath(normalizedEntry) || hasPathTraversal(normalizedEntry)) {
                        continue
                    }

                    val ext = normalizedEntry.substringAfterLast('/').substringAfterLast('.', "").lowercase()
                    when {
                        ext in SubtitleMatchSupport.SubtitleExtensions -> {
                            if (zipEntry.size > MAX_SUBTITLE_ENTRY_BYTES) continue
                            val logicalPath = combineZipEntryRelativePath(zipParentDir, normalizedEntry, workCodes)
                            val ref = "$refPrefix:${entryIndex++}"
                            val candidate = SubtitleMatchSupport.inferCandidate(
                                relativePath = logicalPath,
                                sourceRef = ref,
                                isArchiveEntry = true,
                            ) ?: continue
                            out += candidate to SubtitleSource.LocalZipEntry(
                                zipFile = zipFile,
                                charset = selectedCharset,
                                entryName = zipEntry.name,
                                extension = ext,
                            )
                        }
                        ext == "zip" && depth < MAX_ZIP_DEPTH -> {
                            if (zipEntry.size > MAX_NESTED_ZIP_BYTES) continue
                            val nestedBytes = runCatching {
                                archive.getInputStream(zipEntry).use { input ->
                                    readCappedBytes(input, MAX_NESTED_ZIP_BYTES)
                                }
                            }.getOrNull() ?: continue
                            val nestedParentDir = combineZipEntryRelativePath(
                                zipParentDir = zipParentDir,
                                entryPath = normalizedEntry.substringBeforeLast('/', ""),
                                workCodes = workCodes,
                            )
                            out += scanZipBytes(
                                zipBytes = nestedBytes,
                                zipParentDir = nestedParentDir,
                                workCodes = workCodes,
                                refPrefix = "$refPrefix:nested${entryIndex++}",
                                depth = depth + 1,
                            )
                        }
                    }
                }
            }
        }
        return out
    }

    private fun scanZipBytes(
        zipBytes: ByteArray,
        zipParentDir: String,
        workCodes: List<String>,
        refPrefix: String,
        depth: Int,
    ): List<Pair<SubtitleMatchCandidate, SubtitleSource>> {
        if (zipBytes.isEmpty()) return emptyList()
        val selectedCharset = selectBestZipBytesCharset(zipBytes)
        val out = mutableListOf<Pair<SubtitleMatchCandidate, SubtitleSource>>()
        var entryIndex = 0
        var totalBufferedBytes = 0

        runCatching {
            ZipInputStream(ByteArrayInputStream(zipBytes), selectedCharset).use { zis ->
                var scanned = 0
                while (scanned < MAX_ZIP_ENTRIES_SCANNED) {
                    val zipEntry = zis.nextEntry ?: break
                    scanned += 1
                    try {
                        if (zipEntry.isDirectory) continue
                        val normalizedEntry = normalizeRelativePath(zipEntry.name)
                        if (normalizedEntry.isBlank() || isIgnoredPath(normalizedEntry) || hasPathTraversal(normalizedEntry)) {
                            continue
                        }
                        val ext = normalizedEntry.substringAfterLast('/').substringAfterLast('.', "").lowercase()
                        when {
                            ext in SubtitleMatchSupport.SubtitleExtensions -> {
                                if (zipEntry.size > MAX_SUBTITLE_ENTRY_BYTES) continue
                                if (totalBufferedBytes >= MAX_BUFFERED_ARCHIVE_SUBTITLE_BYTES) continue
                                val remainingBudget = minOf(
                                    MAX_SUBTITLE_ENTRY_BYTES,
                                    MAX_BUFFERED_ARCHIVE_SUBTITLE_BYTES - totalBufferedBytes,
                                )
                                val contentBytes = readCappedBytes(zis, remainingBudget) ?: continue
                                if (contentBytes.isEmpty()) continue
                                totalBufferedBytes += contentBytes.size
                                val logicalPath = combineZipEntryRelativePath(zipParentDir, normalizedEntry, workCodes)
                                val ref = "$refPrefix:${entryIndex++}"
                                val candidate = SubtitleMatchSupport.inferCandidate(
                                    relativePath = logicalPath,
                                    sourceRef = ref,
                                    isArchiveEntry = true,
                                ) ?: continue
                                out += candidate to SubtitleSource.InMemoryBytes(
                                    bytes = contentBytes,
                                    extension = ext,
                                )
                            }
                            ext == "zip" && depth < MAX_ZIP_DEPTH -> {
                                if (zipEntry.size > MAX_NESTED_ZIP_BYTES) continue
                                val nestedBytes = readCappedBytes(zis, MAX_NESTED_ZIP_BYTES) ?: continue
                                val nestedParentDir = combineZipEntryRelativePath(
                                    zipParentDir = zipParentDir,
                                    entryPath = normalizedEntry.substringBeforeLast('/', ""),
                                    workCodes = workCodes,
                                )
                                out += scanZipBytes(
                                    zipBytes = nestedBytes,
                                    zipParentDir = nestedParentDir,
                                    workCodes = workCodes,
                                    refPrefix = "$refPrefix:nested${entryIndex++}",
                                    depth = depth + 1,
                                )
                            }
                        }
                    } finally {
                        runCatching { zis.closeEntry() }
                    }
                }
            }
        }
        return out
    }

    private fun selectBestSubtitle(
        queryPaths: List<String>,
        candidates: List<SubtitleMatchCandidate>,
        sourcesByRef: Map<String, SubtitleSource>,
        audioDurationMs: Long?,
        allowTrackNumberFallback: Boolean,
    ): LocalDownloadSubtitleResult? {
        val bestByRef = LinkedHashMap<String, QueryRankedHit>()
        queryPaths.forEachIndexed { queryIndex, queryPath ->
            val hits = SubtitleMatchSupport.matchRanked(
                mediaRelativePath = queryPath,
                candidates = candidates,
                allowTrackNumberFallback = allowTrackNumberFallback,
            )
            hits.forEach { hit ->
                if (!allowTrackNumberFallback && !hit.isHighConfidence) return@forEach
                if (allowTrackNumberFallback && hit.isHighConfidence) return@forEach
                val ranked = QueryRankedHit(hit = hit, queryIndex = queryIndex)
                val existing = bestByRef[hit.candidate.sourceRef]
                if (existing == null || QueryRankedHitComparator.compare(ranked, existing) < 0) {
                    bestByRef[hit.candidate.sourceRef] = ranked
                }
            }
        }
        if (bestByRef.isEmpty()) return null

        val sortedHits = bestByRef.values.sortedWith(QueryRankedHitComparator)
        val top = sortedHits.first()

        // If multiple candidates tie on match quality & folder affinity and we know audio duration,
        // use duration compatibility (preferring subtitle ending <= audioDuration + 5s and closest ratio)
        // to disambiguate variants such as SE vs 无SE tracks sharing the same filename.
        val tiedGroup = sortedHits.takeWhile { candidateHit ->
            candidateHit.hit.matchTier == top.hit.matchTier &&
                candidateHit.hit.distance == top.hit.distance &&
                candidateHit.hit.commonSuffixLength == top.hit.commonSuffixLength &&
                candidateHit.hit.commonPrefixLength == top.hit.commonPrefixLength &&
                candidateHit.hit.candidate.isArchiveEntry == top.hit.candidate.isArchiveEntry
        }

        if (tiedGroup.size > 1 && audioDurationMs != null && audioDurationMs > 0L) {
            val evaluated = tiedGroup.take(MAX_DURATION_TIEBREAK_CANDIDATES).mapNotNull { rankedHit ->
                val entries = parseSource(sourcesByRef[rankedHit.hit.candidate.sourceRef])
                if (entries.isEmpty()) return@mapNotNull null
                val durationScore = scoreSubtitleDuration(audioDurationMs, entries)
                DurationEvaluatedHit(
                    rankedHit = rankedHit,
                    entries = entries,
                    durationScore = durationScore,
                )
            }
            if (evaluated.isNotEmpty()) {
                val best = evaluated.sortedWith(
                    compareByDescending<DurationEvaluatedHit> { it.durationScore }
                        .thenBy { it.rankedHit.hit.languageRank }
                        .thenBy { it.rankedHit.queryIndex }
                        .thenBy { it.rankedHit.hit.candidate.stablePath }
                ).first()
                return LocalDownloadSubtitleResult(
                    entries = best.entries,
                    isHighConfidence = best.rankedHit.hit.isHighConfidence,
                )
            }
        }

        for (rankedHit in sortedHits) {
            val entries = parseSource(sourcesByRef[rankedHit.hit.candidate.sourceRef])
            if (entries.isNotEmpty()) {
                return LocalDownloadSubtitleResult(
                    entries = entries,
                    isHighConfidence = rankedHit.hit.isHighConfidence,
                )
            }
        }
        return null
    }

    private fun parseSource(source: SubtitleSource?): List<SubtitleEntry> {
        source ?: return emptyList()
        return runCatching {
            when (source) {
                is SubtitleSource.DirectFile -> {
                    val bytes = storage.openInput(source.reference).use { input ->
                        readCappedBytes(input, MAX_SUBTITLE_ENTRY_BYTES)
                    } ?: return emptyList()
                    SubtitleParser.parseBytes(source.extension, bytes)
                }
                is SubtitleSource.LocalZipEntry -> {
                    openZipFile(source.zipFile, source.charset).use { archive ->
                        val entry = archive.getEntry(source.entryName) ?: return emptyList()
                        val bytes = archive.getInputStream(entry).use { input ->
                            readCappedBytes(input, MAX_SUBTITLE_ENTRY_BYTES)
                        } ?: return emptyList()
                        SubtitleParser.parseBytes(source.extension, bytes)
                    }
                }
                is SubtitleSource.InMemoryBytes -> {
                    SubtitleParser.parseBytes(source.extension, source.bytes)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun scoreSubtitleDuration(audioDurationMs: Long, entries: List<SubtitleEntry>): Double {
        val lastEndMs = entries.maxOfOrNull { maxOf(it.startMs, it.endMs) } ?: return 0.0
        if (lastEndMs <= 0L) return 0.0
        if (lastEndMs - audioDurationMs > DURATION_OVERFLOW_TOLERANCE_MS) return 0.0
        val minVal = minOf(audioDurationMs, lastEndMs).toDouble()
        val maxVal = maxOf(audioDurationMs, lastEndMs).toDouble()
        return if (maxVal <= 0.0) 0.0 else (minVal / maxVal).coerceIn(0.0, 1.0)
    }

    private fun buildQueryPaths(target: LyricsTargetContext): List<String> {
        val queries = linkedSetOf<String>()
        fun addQuery(raw: String) {
            val normalized = normalizeRelativePath(raw)
            if (normalized.isNotBlank()) queries.add(normalized)
        }

        if (target.rawRelativePathNoExt.isNotBlank()) {
            addQuery(target.rawRelativePathNoExt)
        }
        if (target.relativePathNoExt.isNotBlank()) {
            addQuery(target.relativePathNoExt)
        }

        val group = normalizeRelativePath(target.group)
        val chapterFileName = ChapterMediaReference.parse(target.mediaId)?.fileName?.trim().orEmpty()
        if (chapterFileName.isNotBlank()) {
            if (group.isNotBlank()) addQuery("$group/$chapterFileName")
            addQuery(chapterFileName)
        }

        val title = target.title.trim()
        if (title.isNotBlank()) {
            if (group.isNotBlank()) addQuery("$group/$title")
            addQuery(title)
        }

        extractUrlMediaFileName(target.mediaId)?.let { fileName ->
            if (group.isNotBlank()) addQuery("$group/$fileName")
            addQuery(fileName)
        }

        return queries.toList()
    }

    private fun extractUrlMediaFileName(mediaId: String): String? {
        val trimmed = mediaId.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true) && !trimmed.startsWith("https://", ignoreCase = true)) {
            return null
        }
        val cleanPath = trimmed.substringBefore('#').substringBefore('?')
        val lastSegment = cleanPath.substringAfterLast('/', "").trim()
        if (lastSegment.isBlank()) return null
        val decoded = runCatching { URLDecoder.decode(lastSegment, "UTF-8") }.getOrDefault(lastSegment).trim()
        val ext = decoded.substringAfterLast('.', "").lowercase()
        return decoded.takeIf {
            decoded.contains('.') && (ext in SubtitleMatchSupport.AudioExtensions || ext in SubtitleMatchSupport.VideoExtensions)
        }
    }

    internal fun rankWorkDirectoryName(
        dirName: String,
        workCodes: List<String>,
        fallbackFolderNames: List<String>,
    ): Int? {
        val trimmed = dirName.trim()
        if (trimmed.isBlank()) return null

        if (workCodes.isNotEmpty()) {
            if (workCodes.any { code -> trimmed.equals(code, ignoreCase = true) }) {
                return 0
            }
            val extracted = AlbumWorkNo.extractWorkNo(trimmed)
            if (extracted.isNotBlank()) {
                if (workCodes.any { code -> extracted.equals(code, ignoreCase = true) }) {
                    return 1
                }
                val extractedCanonical = canonicalNumericWorkCode(extracted)
                if (extractedCanonical != null && workCodes.any { code -> canonicalNumericWorkCode(code) == extractedCanonical }) {
                    return 2
                }
            }
            return null
        }

        if (fallbackFolderNames.any { fallback -> trimmed.equals(fallback, ignoreCase = true) }) {
            return 3
        }
        return null
    }

    private fun canonicalNumericWorkCode(code: String): String? {
        val normalized = AlbumWorkNo.normalizeWorkNo(code, minimumDigits = 1)
        if (normalized.isBlank()) return null
        val digitStart = normalized.indexOfFirst { it.isDigit() }
        if (digitStart <= 0) return null
        val prefix = normalized.substring(0, digitStart)
        val digits = normalized.substring(digitStart).trimStart('0').ifEmpty { "0" }
        return prefix + digits
    }

    private fun combineZipEntryRelativePath(
        zipParentDir: String,
        entryPath: String,
        workCodes: List<String>,
    ): String {
        val normalizedEntry = stripRedundantWorkCodeRoot(normalizeRelativePath(entryPath), workCodes)
        val normalizedParent = normalizeRelativePath(zipParentDir)
        return when {
            normalizedParent.isBlank() -> normalizedEntry
            normalizedEntry.isBlank() -> normalizedParent
            else -> "$normalizedParent/$normalizedEntry"
        }
    }

    private fun stripRedundantWorkCodeRoot(entryPath: String, workCodes: List<String>): String {
        if (workCodes.isEmpty() || !entryPath.contains('/')) return entryPath
        val firstSegment = entryPath.substringBefore('/')
        val remainder = entryPath.substringAfter('/', "")
        if (remainder.isBlank()) return entryPath
        val rank = rankWorkDirectoryName(firstSegment, workCodes, emptyList())
        return if (rank != null) remainder else entryPath
    }

    private fun normalizeRelativePath(raw: String): String {
        return raw.replace('\\', '/').trim().trimStart('/').replace(Regex("/+"), "/")
    }

    private fun isIgnoredPath(normalizedPath: String): Boolean {
        val segments = normalizedPath.split('/')
        if (segments.any { it.equals("__MACOSX", ignoreCase = true) }) return true
        val fileName = segments.lastOrNull().orEmpty()
        return fileName.startsWith("._")
    }

    private fun hasPathTraversal(normalizedPath: String): Boolean {
        return normalizedPath.split('/').any { it == ".." }
    }

    private fun readCappedBytes(input: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun openZipFile(file: File, charset: Charset?): ZipFile {
        return if (charset == null) ZipFile(file) else ZipFile(file, charset)
    }

    private fun selectBestZipFileCharset(zipFile: File): Charset? {
        var bestCharset: Charset? = null
        var bestScore = Int.MIN_VALUE
        zipCandidateCharsets().forEach { charset ->
            runCatching {
                openZipFile(zipFile, charset).use { archive ->
                    val names = archive.entries().asSequence().map { it.name }.take(200).toList()
                    val score = scoreZipEntryNames(names)
                    if (score > bestScore) {
                        bestScore = score
                        bestCharset = charset
                    }
                }
            }
        }
        return bestCharset
    }

    private fun selectBestZipBytesCharset(zipBytes: ByteArray): Charset {
        var bestCharset: Charset = Charsets.UTF_8
        var bestScore = Int.MIN_VALUE
        zipCandidateCharsets().filterNotNull().forEach { charset ->
            runCatching {
                ZipInputStream(ByteArrayInputStream(zipBytes), charset).use { zis ->
                    val names = mutableListOf<String>()
                    while (names.size < 200) {
                        val entry = zis.nextEntry ?: break
                        names += entry.name
                        runCatching { zis.closeEntry() }
                    }
                    val score = scoreZipEntryNames(names)
                    if (score > bestScore) {
                        bestScore = score
                        bestCharset = charset
                    }
                }
            }
        }
        return bestCharset
    }

    private fun zipCandidateCharsets(): List<Charset?> {
        return listOf(
            Charsets.UTF_8,
            runCatching { Charset.forName("MS932") }.getOrNull(),
            runCatching { Charset.forName("Shift_JIS") }.getOrNull(),
            runCatching { Charset.forName("GB18030") }.getOrNull(),
            runCatching { Charset.forName("Big5") }.getOrNull(),
        )
    }

    private fun scoreZipEntryNames(names: List<String>): Int {
        if (names.isEmpty()) return Int.MIN_VALUE
        var score = 0
        names.forEach { name ->
            if (name.isBlank()) {
                score -= 100
                return@forEach
            }
            if ('\uFFFD' in name) score -= 500
            if (name.contains('?')) score -= 20
            if (name.any { it.code in 0xE000..0xF8FF }) score -= 50
            if (name.any { it.code in 0xFF61..0xFF9F }) score -= 25
            if (name.any { it.isLetterOrDigit() }) score += 10
            if (name.any { it.code in 0x3040..0x30FF }) score += 15
            if (name.any { it.code in 0x4E00..0x9FFF }) score += 15
            if (name.any { it in listOf('【', '】', '〜', '～', '・', '「', '」', '（', '）', '！') }) score += 8
            if (name.endsWith("/")) score += 1
        }
        return score
    }

    private sealed interface SubtitleSource {
        data class DirectFile(val reference: String, val extension: String) : SubtitleSource
        data class LocalZipEntry(
            val zipFile: File,
            val charset: Charset?,
            val entryName: String,
            val extension: String,
        ) : SubtitleSource
        data class InMemoryBytes(val bytes: ByteArray, val extension: String) : SubtitleSource
    }

    private data class CollectedCandidates(
        val candidates: List<SubtitleMatchCandidate>,
        val sourcesByRef: Map<String, SubtitleSource>,
    )

    private data class QueryRankedHit(
        val hit: SubtitleMatchHit,
        val queryIndex: Int,
    )

    private data class DurationEvaluatedHit(
        val rankedHit: QueryRankedHit,
        val entries: List<SubtitleEntry>,
        val durationScore: Double,
    )

    private companion object {
        const val MAX_SUBTITLE_ENTRY_BYTES = 5 * 1024 * 1024
        const val MAX_NESTED_ZIP_BYTES = 10 * 1024 * 1024
        const val MAX_SAF_ZIP_BYTES = 25 * 1024 * 1024
        const val MAX_BUFFERED_ARCHIVE_SUBTITLE_BYTES = 12 * 1024 * 1024
        const val MAX_ZIP_ENTRIES_SCANNED = 500
        const val MAX_ZIP_DEPTH = 2
        const val MAX_DURATION_TIEBREAK_CANDIDATES = 6
        const val DURATION_OVERFLOW_TOLERANCE_MS = 5_000L

        val QueryRankedHitComparator = compareBy<QueryRankedHit> { it.hit.matchTier }
            .thenBy { it.hit.distance }
            .thenByDescending { it.hit.commonSuffixLength }
            .thenByDescending { it.hit.commonPrefixLength }
            .thenBy { it.hit.candidate.isArchiveEntry }
            .thenBy { it.hit.languageRank }
            .thenBy { it.queryIndex }
            .thenBy { it.hit.candidate.stablePath }
    }
}
