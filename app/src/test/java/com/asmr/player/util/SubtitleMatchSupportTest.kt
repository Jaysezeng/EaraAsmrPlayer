package com.asmr.player.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitleMatchSupportTest {
    @Test
    fun matchBest_matchesSameBasenameFromDifferentFolderUnderRoot() {
        val candidates = listOfNotNull(
            SubtitleMatchSupport.inferCandidate("lyrics/01 Track A.lrc", "lyrics/01 Track A.lrc")
        )

        val matched = SubtitleMatchSupport.matchBest("disc1/01 Track A", candidates)

        assertEquals("lyrics/01 Track A.lrc", matched?.relativePath)
    }

    @Test
    fun matchBest_prefersNearestDirectoryWhenMultipleFoldersHaveSameSubtitleName() {
        val candidates = listOfNotNull(
            SubtitleMatchSupport.inferCandidate("lyrics/01 Track A.lrc", "lyrics/01 Track A.lrc"),
            SubtitleMatchSupport.inferCandidate("disc1/subs/01 Track A.lrc", "disc1/subs/01 Track A.lrc")
        )

        val matched = SubtitleMatchSupport.matchBest("disc1/audio/01 Track A", candidates)

        assertEquals("disc1/subs/01 Track A.lrc", matched?.relativePath)
    }

    @Test
    fun matchBest_prefersDefaultLanguageBeforeZhAndEn() {
        val candidates = listOfNotNull(
            SubtitleMatchSupport.inferCandidate("lyrics/01 Track A.en.lrc", "lyrics/01 Track A.en.lrc"),
            SubtitleMatchSupport.inferCandidate("lyrics/01 Track A.zh.lrc", "lyrics/01 Track A.zh.lrc"),
            SubtitleMatchSupport.inferCandidate("lyrics/01 Track A.lrc", "lyrics/01 Track A.lrc")
        )

        val matched = SubtitleMatchSupport.matchBest("disc1/01 Track A", candidates)

        assertEquals("lyrics/01 Track A.lrc", matched?.relativePath)
    }

    @Test
    fun matchBest_supportsSubtitleNameThatIncludesMediaExtension() {
        val candidates = listOfNotNull(
            SubtitleMatchSupport.inferCandidate("lyrics/01 Track A.mp3.zh.lrc", "lyrics/01 Track A.mp3.zh.lrc")
        )

        val matched = SubtitleMatchSupport.matchBest("disc1/01 Track A", candidates)

        assertEquals("lyrics/01 Track A.mp3.zh.lrc", matched?.relativePath)
    }

    @Test
    fun matchBest_returnsNullWhenBasenameDoesNotMatch() {
        val candidates = listOfNotNull(
            SubtitleMatchSupport.inferCandidate("lyrics/02 Track B.lrc", "lyrics/02 Track B.lrc")
        )

        val matched = SubtitleMatchSupport.matchBest("disc1/01 Track A", candidates)

        assertNull(matched)
    }

    @Test
    fun matchBest_supportsBcp47LanguageAndDifferentAudioExtension() {
        val candidates = listOfNotNull(
            SubtitleMatchSupport.inferCandidate("subs/01 Track A.wav.zh-CN.vtt", "subs/01 Track A.wav.zh-CN.vtt"),
            SubtitleMatchSupport.inferCandidate("subs/01 Track A.wav.en-US.vtt", "subs/01 Track A.wav.en-US.vtt")
        )

        val matched = SubtitleMatchSupport.matchBest("mp3/01 Track A.mp3", candidates)

        assertEquals("subs/01 Track A.wav.zh-CN.vtt", matched?.relativePath)
    }

    @Test
    fun matchBest_normalizesMacOsNfdJapaneseAndFullwidthPunctuation() {
        val nfdCandidate = "01_か\u3099んは\u3099れ__.lrc"
        val candidates = listOfNotNull(
            SubtitleMatchSupport.inferCandidate(nfdCandidate, nfdCandidate)
        )

        val matched = SubtitleMatchSupport.matchBest("WAV/01　がんばれ！？", candidates)

        assertEquals(nfdCandidate, matched?.relativePath)
    }

    @Test
    fun matchBest_prefersMatchingParentFolderSuffixAcrossFormatDirectories() {
        val candidates = listOfNotNull(
            SubtitleMatchSupport.inferCandidate("Disc2/01.lrc", "Disc2/01.lrc"),
            SubtitleMatchSupport.inferCandidate("WAV/Disc1/01.lrc", "WAV/Disc1/01.lrc")
        )

        val matched = SubtitleMatchSupport.matchBest("MP3/Disc1/01", candidates)

        assertEquals("WAV/Disc1/01.lrc", matched?.relativePath)
    }

    @Test
    fun matchBest_matchesNormalizedTitleWithoutMatchingConflictingTrackNumbers() {
        val candidates = listOfNotNull(
            SubtitleMatchSupport.inferCandidate("02_耳かき.lrc", "02_耳かき.lrc"),
            SubtitleMatchSupport.inferCandidate("1. 耳かき.lrc", "1. 耳かき.lrc")
        )

        val matched = SubtitleMatchSupport.matchBest("WAV/01_耳かき", candidates)

        assertEquals("1. 耳かき.lrc", matched?.relativePath)
    }

    @Test
    fun matchBest_doesNotMatchConflictingTrackNumberEvenWhenTitleMatches() {
        val candidates = listOfNotNull(
            SubtitleMatchSupport.inferCandidate("02_耳かき.lrc", "02_耳かき.lrc")
        )

        val matched = SubtitleMatchSupport.matchBest("WAV/01_耳かき", candidates)

        assertNull(matched)
    }

    @Test
    fun matchBest_trackNumberFallbackMatchesTranslatedSubtitleOnlyWhenEnabled() {
        val candidates = listOfNotNull(
            SubtitleMatchSupport.inferCandidate("01_中文标题.lrc", "01_中文标题.lrc"),
            SubtitleMatchSupport.inferCandidate("02_第二轨.lrc", "02_第二轨.lrc")
        )

        assertNull(SubtitleMatchSupport.matchBest("WAV/01_おやすみ", candidates, allowTrackNumberFallback = false))
        assertEquals(
            "01_中文标题.lrc",
            SubtitleMatchSupport.matchBest("WAV/01_おやすみ", candidates, allowTrackNumberFallback = true)?.relativePath
        )
        assertEquals(
            "01_中文标题.lrc",
            SubtitleMatchSupport.matchBest("japaneseasmr.com/Track 1", candidates, allowTrackNumberFallback = true)?.relativePath
        )
    }

    @Test
    fun matchBest_prefersDirectFileOverArchiveEntryOnTie() {
        val candidates = listOfNotNull(
            SubtitleMatchSupport.inferCandidate("01 Track A.lrc", "zip:01", isArchiveEntry = true),
            SubtitleMatchSupport.inferCandidate("01 Track A.lrc", "file:01", isArchiveEntry = false)
        )

        val matched = SubtitleMatchSupport.matchBest("01 Track A", candidates)

        assertEquals("file:01", matched?.sourceRef)
    }
}
