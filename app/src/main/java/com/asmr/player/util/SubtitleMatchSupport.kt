package com.asmr.player.util

import java.text.Normalizer

internal data class SubtitleMatchCandidate(
    val relativePath: String,
    val sourceRef: String,
    val language: String,
    val stablePath: String,
    val isArchiveEntry: Boolean = false
)

internal data class SubtitleMatchHit(
    val candidate: SubtitleMatchCandidate,
    val matchTier: Int,
    val distance: Int,
    val commonPrefixLength: Int,
    val commonSuffixLength: Int,
    val languageRank: Int
) {
    val isHighConfidence: Boolean
        get() = matchTier <= 2
}

internal object SubtitleMatchSupport {
    val AudioExtensions: Set<String> = setOf("mp3", "flac", "wav", "m4a", "ogg", "aac", "opus", "wma", "alac", "aiff")
    val VideoExtensions: Set<String> = setOf("mp4", "m4v", "mkv", "webm", "mov")
    val SubtitleExtensions: Set<String> = setOf("lrc", "srt", "vtt")
    val PreferredLanguages: List<String> = listOf("default", "zh", "cn", "chs", "ja", "jp", "jpn", "en")

    private val CompoundLanguageRegex = Regex(
        """^(zh|ja|jp|en|ko|kr)[-_](cn|tw|hk|sg|hans|hant|chs|cht|jp|us|gb|kr)$"""
    )

    private val LeadingTrackNumberPatterns: List<Regex> = listOf(
        Regex("""^\s*(?:cd\d+\s*[-_.\s]*)?(?:track|trk|tr)\s*\.?\s*(\d{1,3})(?:\s*[-_.:\s：、・)\]）】]+|\s*$)"""),
        Regex("""^\s*第\s*(\d{1,3})\s*[话話章回部幕]\s*[-_.:\s：、・]*"""),
        Regex("""^\s*[\[(（【]\s*(\d{1,3})\s*[\])）】]\s*[-_.:\s：、・]*"""),
        Regex("""^\s*(\d{1,3})\s*[-_.:\s：、・]+"""),
        Regex("""^\s*(\d{1,3})\s*$""")
    )

    private val IgnoredStemCharsRegex = Regex("""[\s_\-－—–·・/\\|:：*?？!！"'"「」『』<>（）()\[\]【】.。,、~～〜]+""")

    fun inferCandidate(
        relativePath: String,
        sourceRef: String = relativePath,
        isArchiveEntry: Boolean = false
    ): SubtitleMatchCandidate? {
        val normalizedPath = normalizePath(relativePath)
        if (normalizedPath.isBlank()) return null

        val fileName = normalizedPath.substringAfterLast('/')
        val extension = fileName.substringAfterLast('.', "").lowercase()
        if (!SubtitleExtensions.contains(extension)) return null

        val language = inferLanguage(fileName.substringBeforeLast('.'))
        return SubtitleMatchCandidate(
            relativePath = normalizedPath,
            sourceRef = sourceRef,
            language = language,
            stablePath = nfcLower(normalizedPath),
            isArchiveEntry = isArchiveEntry
        )
    }

    fun matchBest(
        mediaRelativePath: String,
        candidates: Iterable<SubtitleMatchCandidate>,
        allowTrackNumberFallback: Boolean = false
    ): SubtitleMatchCandidate? {
        return matchRanked(
            mediaRelativePath = mediaRelativePath,
            candidates = candidates,
            allowTrackNumberFallback = allowTrackNumberFallback
        ).firstOrNull()?.candidate
    }

    fun matchRanked(
        mediaRelativePath: String,
        candidates: Iterable<SubtitleMatchCandidate>,
        allowTrackNumberFallback: Boolean = false
    ): List<SubtitleMatchHit> {
        val mediaPath = normalizePath(mediaRelativePath)
        if (mediaPath.isBlank()) return emptyList()

        val mediaFileName = mediaPath.substringAfterLast('/')
        val mediaFileNameLower = nfcLower(mediaFileName)
        val mediaStem = extractMediaStem(mediaFileNameLower)
        val mediaNormalizedToken = normalizeStemToken(mediaStem)
        val mediaNumberTitle = extractNumberAndTitle(mediaStem)
        val mediaDirSegments = directorySegments(mediaPath)

        return candidates
            .mapNotNull { candidate ->
                val candidateKeys = candidateBaseNames(candidate.relativePath)
                if (candidateKeys.isEmpty()) return@mapNotNull null

                val matchTier = evaluateMatchTier(
                    mediaFileNameLower = mediaFileNameLower,
                    mediaStem = mediaStem,
                    mediaNormalizedToken = mediaNormalizedToken,
                    mediaNumberTitle = mediaNumberTitle,
                    candidateKeys = candidateKeys,
                    allowTrackNumberFallback = allowTrackNumberFallback
                ) ?: return@mapNotNull null

                val candidateDirSegments = directorySegments(candidate.relativePath)
                val commonPrefixLength = commonPrefixLength(mediaDirSegments, candidateDirSegments)
                val commonSuffixLength = commonSuffixLength(mediaDirSegments, candidateDirSegments)
                val bestCommon = maxOf(commonPrefixLength, commonSuffixLength)
                val distance = (mediaDirSegments.size - bestCommon) +
                    (candidateDirSegments.size - bestCommon)
                SubtitleMatchHit(
                    candidate = candidate,
                    matchTier = matchTier,
                    distance = distance,
                    commonPrefixLength = commonPrefixLength,
                    commonSuffixLength = commonSuffixLength,
                    languageRank = languageRank(candidate.language)
                )
            }
            .sortedWith(
                compareBy<SubtitleMatchHit> { it.matchTier }
                    .thenBy { it.distance }
                    .thenByDescending { it.commonSuffixLength }
                    .thenByDescending { it.commonPrefixLength }
                    .thenBy { it.candidate.isArchiveEntry }
                    .thenBy { it.languageRank }
                    .thenBy { it.candidate.stablePath }
            )
    }

    private fun evaluateMatchTier(
        mediaFileNameLower: String,
        mediaStem: String,
        mediaNormalizedToken: String,
        mediaNumberTitle: NumberAndTitle,
        candidateKeys: Set<String>,
        allowTrackNumberFallback: Boolean
    ): Int? {
        // Tier 0: Exact NFC case-insensitive stem match (handles double extensions & language tags).
        if (candidateKeys.any { key -> key == mediaStem || key == mediaFileNameLower }) {
            return 0
        }

        // Tier 1: NFKC + separator/punctuation normalized stem match (preserves CJK & digits).
        if (mediaNormalizedToken.isNotBlank()) {
            if (candidateKeys.any { key -> normalizeStemToken(key) == mediaNormalizedToken }) {
                return 1
            }
        }

        // Tier 2: Leading track-number normalized title match (never matches conflicting track numbers).
        val candidateParsed = candidateKeys.map { extractNumberAndTitle(it) }
        val tier2Match = candidateParsed.any { cand ->
            val numbersCompatible = mediaNumberTitle.number == null ||
                cand.number == null ||
                mediaNumberTitle.number == cand.number
            val sameSpecificTitle = mediaNumberTitle.titleToken.length >= 2 &&
                cand.titleToken == mediaNumberTitle.titleToken &&
                numbersCompatible
            val samePureNumber = mediaNumberTitle.titleToken.isEmpty() &&
                cand.titleToken.isEmpty() &&
                mediaNumberTitle.number != null &&
                mediaNumberTitle.number == cand.number
            sameSpecificTitle || samePureNumber
        }
        if (tier2Match) return 2

        // Tier 3: Track-number-only fallback (e.g. translated CN subtitle filenames vs JP/Track-N audio).
        if (allowTrackNumberFallback && mediaNumberTitle.number != null) {
            if (candidateParsed.any { cand -> cand.number != null && cand.number == mediaNumberTitle.number }) {
                return 3
            }
        }

        return null
    }

    private fun extractMediaStem(mediaFileNameLower: String): String {
        val ext = mediaFileNameLower.substringAfterLast('.', "")
        return if (
            mediaFileNameLower.contains('.') &&
            (isMediaExtensionToken(ext) || SubtitleExtensions.contains(ext) || ext == "m3u8")
        ) {
            mediaFileNameLower.substringBeforeLast('.').trim()
        } else {
            mediaFileNameLower.trim()
        }
    }

    private fun inferLanguage(baseName: String): String {
        val tokens = nfcLower(baseName).split('.').filter { it.isNotBlank() }
        val last = tokens.lastOrNull().orEmpty()
        if (isLanguageToken(last)) return normalizeLanguageTag(last)
        if (tokens.size >= 2 && isMediaExtensionToken(last)) {
            val prev = tokens[tokens.lastIndex - 1]
            if (isLanguageToken(prev)) return normalizeLanguageTag(prev)
        }
        return "default"
    }

    private fun candidateBaseNames(relativePath: String): Set<String> {
        val fileName = normalizePath(relativePath).substringAfterLast('/')
        val extRemovedBase = nfcLower(fileName.substringBeforeLast('.')).trim()
        if (extRemovedBase.isBlank()) return emptySet()

        val keys = linkedSetOf<String>()
        fun addKey(value: String) {
            val normalized = nfcLower(value).trim()
            if (normalized.isNotBlank()) keys.add(normalized)
        }

        addKey(extRemovedBase)

        var current = extRemovedBase
        repeat(2) {
            if (!current.contains('.')) return@repeat
            val tail = current.substringAfterLast('.').trim()
            if (isLanguageToken(tail) || isMediaExtensionToken(tail)) {
                val stripped = current.substringBeforeLast('.').trim()
                if (stripped.isNotBlank() && stripped != current) {
                    addKey(stripped)
                    current = stripped
                } else {
                    return@repeat
                }
            } else {
                return@repeat
            }
        }

        return keys
    }

    private fun extractNumberAndTitle(rawStem: String): NumberAndTitle {
        val nfkc = Normalizer.normalize(rawStem.trim(), Normalizer.Form.NFKC).lowercase()
        for (pattern in LeadingTrackNumberPatterns) {
            val match = pattern.find(nfkc) ?: continue
            val num = match.groupValues[1].toIntOrNull() ?: continue
            val remainder = nfkc.substring(match.range.last + 1)
            return NumberAndTitle(
                number = num,
                titleToken = normalizeStemToken(remainder)
            )
        }
        return NumberAndTitle(
            number = null,
            titleToken = normalizeStemToken(nfkc)
        )
    }

    private fun normalizeStemToken(value: String): String {
        if (value.isBlank()) return ""
        val nfkc = Normalizer.normalize(value.trim(), Normalizer.Form.NFKC).lowercase()
        return IgnoredStemCharsRegex.replace(nfkc, "")
    }

    private fun nfcLower(value: String): String {
        if (value.isBlank()) return ""
        return Normalizer.normalize(value, Normalizer.Form.NFC).lowercase()
    }

    private fun isLanguageToken(value: String): Boolean {
        val lower = value.trim().lowercase()
        if (CompoundLanguageRegex.matches(lower)) return true
        if (lower.length !in 2..4) return false
        if (!lower.all { it in 'a'..'z' }) return false
        return !isMediaExtensionToken(lower) && !SubtitleExtensions.contains(lower)
    }

    private fun normalizeLanguageTag(token: String): String {
        return token.trim().lowercase().replace('_', '-')
    }

    private fun isMediaExtensionToken(value: String): Boolean {
        return AudioExtensions.contains(value) || VideoExtensions.contains(value)
    }

    private fun normalizePath(path: String): String {
        return path.replace('\\', '/').trim().trimStart('/').replace(Regex("/+"), "/")
    }

    private fun directorySegments(path: String): List<String> {
        val normalized = normalizePath(path)
        if (!normalized.contains('/')) return emptyList()
        return normalized.substringBeforeLast('/')
            .split('/')
            .map { Normalizer.normalize(it.trim(), Normalizer.Form.NFKC).lowercase() }
            .filter { it.isNotBlank() }
    }

    private fun commonPrefixLength(a: List<String>, b: List<String>): Int {
        val limit = minOf(a.size, b.size)
        for (index in 0 until limit) {
            if (a[index] != b[index]) return index
        }
        return limit
    }

    private fun commonSuffixLength(a: List<String>, b: List<String>): Int {
        val limit = minOf(a.size, b.size)
        for (offset in 0 until limit) {
            if (a[a.lastIndex - offset] != b[b.lastIndex - offset]) return offset
        }
        return limit
    }

    private fun languageRank(language: String): Int {
        val normalized = normalizeLanguageTag(language)
        val direct = PreferredLanguages.indexOf(normalized)
        if (direct >= 0) return direct * 10
        return when (normalized) {
            "zh-cn", "zh-hans", "sc" -> PreferredLanguages.indexOf("zh") * 10 + 1
            "zh-sg" -> PreferredLanguages.indexOf("zh") * 10 + 2
            "zh-tw", "zh-hant", "zh-hk", "cht", "tc" -> PreferredLanguages.indexOf("chs") * 10 + 5
            "ja-jp" -> PreferredLanguages.indexOf("ja") * 10 + 1
            "en-us", "en-gb", "eng" -> PreferredLanguages.indexOf("en") * 10 + 1
            "ko", "kr", "ko-kr" -> PreferredLanguages.size * 10
            else -> Int.MAX_VALUE
        }
    }

    private data class NumberAndTitle(
        val number: Int?,
        val titleToken: String
    )
}
