package com.asmr.player.data.remote.asmrone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AsmrOneAccountClientTest {

    @Test
    fun parseAsmrOneLoginResponse_extractsTokenAndUser() {
        val raw = """
            {
              "token": "eyJhbGciOiJIUzI1NiJ9.payload.sig",
              "user": {
                "name": "alice",
                "group": "user",
                "loggedIn": true
              }
            }
        """.trimIndent()

        val parsed = parseAsmrOneLoginResponse(raw, fallbackUsername = "fallback")
        assertNotNull(parsed)
        parsed!!
        assertEquals("eyJhbGciOiJIUzI1NiJ9.payload.sig", parsed.token)
        assertEquals("alice", parsed.user.name)
        assertEquals("user", parsed.user.group)
        assertTrue(parsed.user.loggedIn)
    }

    @Test
    fun parseAsmrOneLoginResponse_returnsNullWithoutToken() {
        assertNull(parseAsmrOneLoginResponse("""{"error":"Invalid credentials"}"""))
    }

    @Test
    fun parseAsmrOneUserProfile_handlesLoggedInAndLoggedOut() {
        val loggedOut = parseAsmrOneUserProfile("""{"user":{"loggedIn":false},"auth":true}""")
        assertNotNull(loggedOut)
        assertFalse(loggedOut!!.loggedIn)

        val loggedIn = parseAsmrOneUserProfile("""{"user":{"name":"bob","group":"user","loggedIn":true}}""")
        assertNotNull(loggedIn)
        assertTrue(loggedIn!!.loggedIn)
        assertEquals("bob", loggedIn.name)
    }

    @Test
    fun extractAsmrOneErrorMessage_supportsErrorAndValidationArray() {
        assertEquals(
            "No authorization token was found",
            extractAsmrOneErrorMessage("""{"error":"No authorization token was found"}""")
        )
        assertEquals(
            "Invalid value",
            extractAsmrOneErrorMessage("""{"errors":[{"msg":"Invalid value","param":"id"}]}""")
        )
    }

    @Test
    fun parseAsmrOneWorksPage_parsesWorksAndPagination() {
        val raw = """
            {
              "works": [
                {
                  "id": 1754678,
                  "source_id": "RJ01754678",
                  "title": "测试 ASMR 作品",
                  "circle": { "name": "测试社团" },
                  "vas": [{ "name": "声优A" }, { "name": "声优B" }],
                  "mainCoverUrl": "https://api.asmr-200.com/api/cover/1754678.jpg?type=main",
                  "progress": "marked",
                  "userRating": 5,
                  "review_text": "很好听",
                  "duration": 3600,
                  "has_subtitle": true,
                  "release": "2026-10-31"
                }
              ],
              "pagination": {
                "currentPage": 1,
                "pageSize": 20,
                "totalCount": 42
              }
            }
        """.trimIndent()

        val page = parseAsmrOneWorksPage(raw, baseUrl = "https://api.asmr-200.com/api/", defaultPage = 1)
        assertEquals(1, page.works.size)
        val work = page.works.single()
        assertEquals(1754678, work.id)
        assertEquals("RJ01754678", work.rjCode)
        assertEquals("测试 ASMR 作品", work.title)
        assertEquals("测试社团", work.circle)
        assertEquals(listOf("声优A", "声优B"), work.cvs)
        assertEquals("marked", work.progress)
        assertEquals(5, work.userRating)
        assertTrue(work.hasSubtitle)
        assertTrue(page.pagination.hasMore)
        assertEquals(42, page.pagination.totalCount)
    }

    @Test
    fun parseAsmrOnePlaylistsPage_translatesSystemNamesAndReadsExistFlag() {
        val raw = """
            {
              "playlists": [
                {
                  "id": "pl-1",
                  "name": "__SYS_PLAYLIST_MARKED",
                  "description": "",
                  "works_count": 12,
                  "privacy": 0,
                  "user_name": "alice",
                  "latestWorkID": 1754678,
                  "exist": true
                },
                {
                  "id": "pl-2",
                  "name": "助眠精选",
                  "description": "睡前必听",
                  "works_count": 8,
                  "privacy": 1,
                  "user_name": "alice",
                  "exist": false
                }
              ],
              "pagination": {
                "page": 1,
                "pageSize": 50,
                "totalCount": 2
              }
            }
        """.trimIndent()

        val page = parseAsmrOnePlaylistsPage(raw, baseUrl = "https://api.asmr-200.com/api/")
        assertEquals(2, page.playlists.size)
        assertEquals("我标记的作品", page.playlists[0].name)
        assertEquals(12, page.playlists[0].worksCount)
        assertTrue(page.playlists[0].exist)
        assertEquals("https://api.asmr-200.com/api/cover/1754678.jpg?type=main", page.playlists[0].coverUrl)
        assertEquals("助眠精选", page.playlists[1].name)
        assertFalse(page.playlists[1].exist)
        assertFalse(page.pagination.hasMore)
    }
}
