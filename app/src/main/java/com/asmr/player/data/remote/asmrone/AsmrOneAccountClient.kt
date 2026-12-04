package com.asmr.player.data.remote.asmrone

import com.asmr.player.data.remote.NetworkHeaders
import com.asmr.player.data.remote.api.Asmr200Api
import com.asmr.player.data.remote.api.AsmrOneEndpoint
import com.asmr.player.data.remote.auth.AsmrOneAuthStore
import com.asmr.player.data.remote.awaitResponse
import com.asmr.player.data.settings.SettingsRepository
import com.asmr.player.util.DlsiteWorkNo
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

enum class AsmrOneProgressFilter(val apiValue: String?, val label: String) {
    ALL(null, "全部评价"),
    MARKED("marked", "想听"),
    LISTENING("listening", "在听"),
    LISTENED("listened", "听过"),
    REPLAY("replay", "重听"),
    POSTPONED("postponed", "搁置");

    companion object {
        fun fromApiValue(raw: String?): AsmrOneProgressFilter? {
            val v = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.apiValue == v }
        }
    }
}

enum class AsmrOnePlaylistFilter(val apiValue: String, val label: String) {
    ALL("all", "全部歌单"),
    OWNED("owned", "我创建的"),
    LIKED("liked", "我收藏的")
}

data class AsmrOneUserProfile(
    val name: String,
    val group: String = "",
    val loggedIn: Boolean = false
)

data class AsmrOneLoginResult(
    val token: String,
    val user: AsmrOneUserProfile
)

data class AsmrOneCloudWork(
    val id: Int,
    val rjCode: String,
    val title: String,
    val circle: String,
    val cvs: List<String>,
    val coverUrl: String,
    val progress: String?,
    val userRating: Int?,
    val reviewText: String,
    val durationSeconds: Int,
    val hasSubtitle: Boolean,
    val releaseDate: String
)

data class AsmrOnePagination(
    val currentPage: Int,
    val pageSize: Int,
    val totalCount: Int
) {
    val hasMore: Boolean
        get() = pageSize > 0 && currentPage * pageSize < totalCount
}

data class AsmrOneWorksPage(
    val works: List<AsmrOneCloudWork>,
    val pagination: AsmrOnePagination
)

data class AsmrOneCloudPlaylist(
    val id: String,
    val name: String,
    val description: String,
    val worksCount: Int,
    val privacy: Int,
    val userName: String,
    val coverUrl: String,
    val exist: Boolean = false
)

data class AsmrOnePlaylistsPage(
    val playlists: List<AsmrOneCloudPlaylist>,
    val pagination: AsmrOnePagination
)

@Singleton
class AsmrOneAccountClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val gson: Gson,
    private val settingsRepository: SettingsRepository,
    private val authStore: AsmrOneAuthStore
) {
    private val client by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    suspend fun activeBaseUrl(): String {
        val configured = runCatching { settingsRepository.asmrOneSite.first() }
            .getOrDefault(AsmrOneEndpoint.MIRROR_200)
        return AsmrOneEndpoint.directBaseUrl(configured) ?: Asmr200Api.BASE_URL
    }

    suspend fun activeSiteDisplayName(): String {
        val configured = runCatching { settingsRepository.asmrOneSite.first() }
            .getOrDefault(AsmrOneEndpoint.MIRROR_200)
        val normalized = AsmrOneEndpoint.normalize(configured)
        return if (normalized == AsmrOneEndpoint.BACKUP) {
            AsmrOneEndpoint.displayName(AsmrOneEndpoint.MIRROR_200)
        } else {
            AsmrOneEndpoint.displayName(normalized)
        }
    }

    suspend fun login(username: String, password: String): AsmrOneLoginResult = withContext(Dispatchers.IO) {
        val cleanName = username.trim()
        require(cleanName.isNotBlank()) { "用户名不能为空" }
        require(password.isNotBlank()) { "密码不能为空" }

        val url = "${activeBaseUrl()}auth/me"
        val payload = gson.toJson(mapOf("name" to cleanName, "password" to password))
        val request = Request.Builder()
            .url(url)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .header("Accept", "application/json, text/plain, */*")
            .header(NetworkHeaders.HEADER_SKIP_ASMR_ONE_AUTH, NetworkHeaders.SKIP_ASMR_ONE_AUTH_ON)
            .header(NetworkHeaders.HEADER_SILENT_IO_ERROR, NetworkHeaders.SILENT_IO_ERROR_ON)
            .build()

        val result = client.newCall(request).awaitResponse().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val msg = extractAsmrOneErrorMessage(raw)
                    .ifBlank { "登录失败 (HTTP ${resp.code})" }
                throw IOException(msg)
            }
            parseAsmrOneLoginResponse(raw, fallbackUsername = cleanName)
                ?: throw IOException("登录响应解析失败，未获取到 Token")
        }

        authStore.saveSession(
            token = result.token,
            username = result.user.name.ifBlank { cleanName },
            group = result.user.group
        )
        result
    }

    suspend fun verifySession(): AsmrOneUserProfile = withContext(Dispatchers.IO) {
        val token = authStore.getToken()
        if (token.isBlank()) throw IOException("尚未登录 asmr.one")
        val url = "${activeBaseUrl()}auth/me"
        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json, text/plain, */*")
            .header("Authorization", "Bearer $token")
            .header(NetworkHeaders.HEADER_SILENT_IO_ERROR, NetworkHeaders.SILENT_IO_ERROR_ON)
            .build()

        client.newCall(request).awaitResponse().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (resp.code == 401) {
                throw IOException("登录状态已过期，请重新登录")
            }
            if (!resp.isSuccessful) {
                throw IOException(extractAsmrOneErrorMessage(raw).ifBlank { "校验失败 (HTTP ${resp.code})" })
            }
            val profile = parseAsmrOneUserProfile(raw)
            if (profile == null || !profile.loggedIn) {
                throw IOException("登录状态已失效，请重新登录")
            }
            authStore.updateProfile(profile.name, profile.group)
            profile
        }
    }

    suspend fun fetchReviews(
        filter: AsmrOneProgressFilter = AsmrOneProgressFilter.ALL,
        page: Int = 1,
        order: String = "updated_at",
        sort: String = "desc"
    ): AsmrOneWorksPage = withContext(Dispatchers.IO) {
        val token = requireAuthToken()
        val baseUrl = activeBaseUrl()
        val url = "${baseUrl}review".toHttpUrl().newBuilder()
            .addQueryParameter("order", order)
            .addQueryParameter("sort", sort)
            .addQueryParameter("page", page.coerceAtLeast(1).toString())
            .apply {
                filter.apiValue?.let { addQueryParameter("filter", it) }
            }
            .build()

        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json, text/plain, */*")
            .header("Authorization", "Bearer $token")
            .header(NetworkHeaders.HEADER_SILENT_IO_ERROR, NetworkHeaders.SILENT_IO_ERROR_ON)
            .build()

        client.newCall(request).awaitResponse().use { resp ->
            val raw = resp.body?.string().orEmpty()
            handleErrorResponse(resp.code, raw, "获取收藏失败")
            parseAsmrOneWorksPage(raw, baseUrl = baseUrl, defaultPage = page)
        }
    }

    suspend fun fetchPlaylists(
        filterBy: AsmrOnePlaylistFilter = AsmrOnePlaylistFilter.ALL,
        page: Int = 1,
        pageSize: Int = 50
    ): AsmrOnePlaylistsPage = withContext(Dispatchers.IO) {
        val token = requireAuthToken()
        val baseUrl = activeBaseUrl()
        val url = "${baseUrl}playlist/get-playlists".toHttpUrl().newBuilder()
            .addQueryParameter("page", page.coerceAtLeast(1).toString())
            .addQueryParameter("pageSize", pageSize.coerceIn(1, 100).toString())
            .addQueryParameter("filterBy", filterBy.apiValue)
            .build()

        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json, text/plain, */*")
            .header("Authorization", "Bearer $token")
            .header(NetworkHeaders.HEADER_SILENT_IO_ERROR, NetworkHeaders.SILENT_IO_ERROR_ON)
            .build()

        client.newCall(request).awaitResponse().use { resp ->
            val raw = resp.body?.string().orEmpty()
            handleErrorResponse(resp.code, raw, "获取歌单失败")
            parseAsmrOnePlaylistsPage(raw, baseUrl = baseUrl, defaultPage = page, defaultPageSize = pageSize)
        }
    }

    suspend fun fetchPlaylistWorks(
        playlistId: String,
        page: Int = 1,
        pageSize: Int = 20
    ): AsmrOneWorksPage = withContext(Dispatchers.IO) {
        val token = requireAuthToken()
        val baseUrl = activeBaseUrl()
        val url = "${baseUrl}playlist/get-playlist-works".toHttpUrl().newBuilder()
            .addQueryParameter("id", playlistId.trim())
            .addQueryParameter("page", page.coerceAtLeast(1).toString())
            .addQueryParameter("pageSize", pageSize.coerceIn(1, 100).toString())
            .build()

        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json, text/plain, */*")
            .header("Authorization", "Bearer $token")
            .header(NetworkHeaders.HEADER_SILENT_IO_ERROR, NetworkHeaders.SILENT_IO_ERROR_ON)
            .build()

        client.newCall(request).awaitResponse().use { resp ->
            val raw = resp.body?.string().orEmpty()
            handleErrorResponse(resp.code, raw, "获取歌单作品失败")
            parseAsmrOneWorksPage(raw, baseUrl = baseUrl, defaultPage = page)
        }
    }

    suspend fun fetchWorkPlaylistStatus(
        workId: Int,
        page: Int = 1,
        pageSize: Int = 50
    ): AsmrOnePlaylistsPage = withContext(Dispatchers.IO) {
        val token = requireAuthToken()
        val baseUrl = activeBaseUrl()
        val url = "${baseUrl}playlist/get-work-exist-status-in-my-playlists".toHttpUrl().newBuilder()
            .addQueryParameter("workID", workId.toString())
            .addQueryParameter("page", page.coerceAtLeast(1).toString())
            .addQueryParameter("pageSize", pageSize.coerceIn(1, 100).toString())
            .addQueryParameter("version", "2")
            .build()

        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json, text/plain, */*")
            .header("Authorization", "Bearer $token")
            .header(NetworkHeaders.HEADER_SILENT_IO_ERROR, NetworkHeaders.SILENT_IO_ERROR_ON)
            .build()

        client.newCall(request).awaitResponse().use { resp ->
            val raw = resp.body?.string().orEmpty()
            handleErrorResponse(resp.code, raw, "获取作品歌单状态失败")
            parseAsmrOnePlaylistsPage(raw, baseUrl = baseUrl, defaultPage = page, defaultPageSize = pageSize)
        }
    }

    suspend fun fetchWorkUserReview(workId: Int): Pair<String?, Int?> = withContext(Dispatchers.IO) {
        val token = requireAuthToken()
        val url = "${activeBaseUrl()}work/$workId"
        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json, text/plain, */*")
            .header("Authorization", "Bearer $token")
            .header(NetworkHeaders.HEADER_SILENT_IO_ERROR, NetworkHeaders.SILENT_IO_ERROR_ON)
            .build()

        client.newCall(request).awaitResponse().use { resp ->
            if (!resp.isSuccessful) return@use null to null
            val raw = resp.body?.string().orEmpty()
            val obj = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull() ?: return@use null to null
            val progress = obj.optString("progress").takeIf(String::isNotBlank)
            val rating = obj.optInt("userRating")?.takeIf { it in 1..5 }
            progress to rating
        }
    }

    suspend fun updateReview(
        workId: Int,
        progress: String?,
        rating: Int? = null,
        reviewText: String? = null
    ) = withContext(Dispatchers.IO) {
        val token = requireAuthToken()
        val url = "${activeBaseUrl()}review"
        val bodyMap = LinkedHashMap<String, Any?>()
        bodyMap["work_id"] = workId
        if (!progress.isNullOrBlank()) bodyMap["progress"] = progress
        if (rating != null && rating in 1..5) bodyMap["rating"] = rating
        if (reviewText != null) bodyMap["review_text"] = reviewText

        val request = Request.Builder()
            .url(url)
            .put(gson.toJson(bodyMap).toRequestBody(JSON_MEDIA_TYPE))
            .header("Accept", "application/json, text/plain, */*")
            .header("Authorization", "Bearer $token")
            .header(NetworkHeaders.HEADER_SILENT_IO_ERROR, NetworkHeaders.SILENT_IO_ERROR_ON)
            .build()

        client.newCall(request).awaitResponse().use { resp ->
            val raw = resp.body?.string().orEmpty()
            handleErrorResponse(resp.code, raw, "更新收听进度失败")
        }
    }

    suspend fun deleteReview(workId: Int) = withContext(Dispatchers.IO) {
        val token = requireAuthToken()
        val url = "${activeBaseUrl()}review".toHttpUrl().newBuilder()
            .addQueryParameter("work_id", workId.toString())
            .build()
        val request = Request.Builder()
            .url(url)
            .delete()
            .header("Accept", "application/json, text/plain, */*")
            .header("Authorization", "Bearer $token")
            .header(NetworkHeaders.HEADER_SILENT_IO_ERROR, NetworkHeaders.SILENT_IO_ERROR_ON)
            .build()

        client.newCall(request).awaitResponse().use { resp ->
            val raw = resp.body?.string().orEmpty()
            handleErrorResponse(resp.code, raw, "清除收听进度失败")
        }
    }

    suspend fun setWorkInPlaylist(
        playlistId: String,
        workId: Int,
        add: Boolean
    ) = withContext(Dispatchers.IO) {
        val token = requireAuthToken()
        val endpoint = if (add) "playlist/add-works-to-playlist" else "playlist/remove-works-from-playlist"
        val url = "${activeBaseUrl()}$endpoint"
        val payload = gson.toJson(mapOf("id" to playlistId, "works" to listOf(workId)))
        val request = Request.Builder()
            .url(url)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .header("Accept", "application/json, text/plain, */*")
            .header("Authorization", "Bearer $token")
            .header(NetworkHeaders.HEADER_SILENT_IO_ERROR, NetworkHeaders.SILENT_IO_ERROR_ON)
            .build()

        client.newCall(request).awaitResponse().use { resp ->
            val raw = resp.body?.string().orEmpty()
            handleErrorResponse(resp.code, raw, if (add) "加入歌单失败" else "移出歌单失败")
        }
    }

    suspend fun resolveWorkIdByRj(rjCode: String): Int? = withContext(Dispatchers.IO) {
        val normalized = DlsiteWorkNo.normalizeWorkNo(rjCode)
        if (normalized.isBlank()) return@withContext null
        val encoded = URLEncoder.encode(normalized, "UTF-8")
        val baseUrl = activeBaseUrl()
        val url = "${baseUrl}search/$encoded".toHttpUrl().newBuilder()
            .addQueryParameter("page", "1")
            .addQueryParameter("pageSize", "10")
            .addQueryParameter("includeTranslationWorks", "true")
            .build()

        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json, text/plain, */*")
            .header(NetworkHeaders.HEADER_SILENT_IO_ERROR, NetworkHeaders.SILENT_IO_ERROR_ON)
            .build()

        client.newCall(request).awaitResponse().use { resp ->
            if (!resp.isSuccessful) return@use null
            val page = parseAsmrOneWorksPage(resp.body?.string().orEmpty(), baseUrl = baseUrl, defaultPage = 1)
            page.works.firstOrNull { it.rjCode.equals(normalized, ignoreCase = true) }?.id
                ?: page.works.firstOrNull()?.id
        }
    }

    private fun requireAuthToken(): String {
        val token = authStore.getToken()
        if (token.isBlank()) throw IOException("请先登录 asmr.one 账号")
        return token
    }

    private fun handleErrorResponse(code: Int, raw: String, fallbackLabel: String) {
        if (code in 200..299) return
        if (code == 401) throw IOException("asmr.one 登录已过期，请重新登录")
        val msg = extractAsmrOneErrorMessage(raw)
        throw IOException(msg.ifBlank { "$fallbackLabel (HTTP $code)" })
    }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

internal fun extractAsmrOneErrorMessage(raw: String): String {
    if (raw.isBlank()) return ""
    val obj = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull() ?: return ""
    val direct = obj.optString("error").ifBlank { obj.optString("message") }
    if (direct.isNotBlank()) return direct
    val errors = obj.getAsJsonArray("errors") ?: return ""
    return errors.mapNotNull { el ->
        val m = el.takeIf(JsonElement::isJsonObject)?.asJsonObject
        m?.optString("msg")?.takeIf(String::isNotBlank)
    }.joinToString("; ")
}

internal fun parseAsmrOneLoginResponse(raw: String, fallbackUsername: String = ""): AsmrOneLoginResult? {
    val obj = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull() ?: return null
    val token = obj.optString("token")
    if (token.isBlank()) return null
    val userObj = obj.get("user")?.takeIf(JsonElement::isJsonObject)?.asJsonObject
    val user = AsmrOneUserProfile(
        name = userObj?.optString("name").orEmpty().ifBlank { fallbackUsername },
        group = userObj?.optString("group").orEmpty(),
        loggedIn = userObj?.optBoolean("loggedIn") ?: true
    )
    return AsmrOneLoginResult(token = token, user = user)
}

internal fun parseAsmrOneUserProfile(raw: String): AsmrOneUserProfile? {
    val obj = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull() ?: return null
    val userObj = obj.get("user")?.takeIf(JsonElement::isJsonObject)?.asJsonObject ?: return null
    return AsmrOneUserProfile(
        name = userObj.optString("name"),
        group = userObj.optString("group"),
        loggedIn = userObj.optBoolean("loggedIn") ?: false
    )
}

internal fun parseAsmrOneWorksPage(
    raw: String,
    baseUrl: String = Asmr200Api.BASE_URL,
    defaultPage: Int = 1
): AsmrOneWorksPage {
    val root = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull()
        ?: return AsmrOneWorksPage(emptyList(), AsmrOnePagination(defaultPage, 0, 0))
    val worksArr = root.getAsJsonArray("works")
    val works = worksArr?.mapNotNull { el ->
        el.takeIf(JsonElement::isJsonObject)?.asJsonObject?.let { parseAsmrOneWorkObject(it, baseUrl) }
    }.orEmpty()
    val pagObj = root.get("pagination")?.takeIf(JsonElement::isJsonObject)?.asJsonObject
    val pagination = AsmrOnePagination(
        currentPage = pagObj?.optInt("currentPage") ?: pagObj?.optInt("page") ?: defaultPage,
        pageSize = pagObj?.optInt("pageSize") ?: works.size,
        totalCount = pagObj?.optInt("totalCount") ?: works.size
    )
    return AsmrOneWorksPage(works = works, pagination = pagination)
}

private fun parseAsmrOneWorkObject(obj: JsonObject, baseUrl: String): AsmrOneCloudWork? {
    val id = obj.optInt("id") ?: 0
    val rawSourceId = obj.optString("source_id").ifBlank { obj.optString("sourceId") }
    val rjCode = DlsiteWorkNo.normalizeWorkNo(rawSourceId)
        .ifBlank { if (id > 0) "RJ$id" else "" }
    val title = obj.optString("title")
    if (id <= 0 && rjCode.isBlank()) return null

    val circleObj = obj.get("circle")?.takeIf(JsonElement::isJsonObject)?.asJsonObject
    val circle = circleObj?.optString("name").orEmpty().ifBlank { obj.optString("name") }

    val cvs = obj.getAsJsonArray("vas")?.mapNotNull { el ->
        el.takeIf(JsonElement::isJsonObject)?.asJsonObject?.optString("name")?.takeIf(String::isNotBlank)
    }.orEmpty()

    val rawCover = obj.optString("mainCoverUrl")
        .ifBlank { obj.optString("main_cover_url") }
        .ifBlank { obj.optString("thumbnailCoverUrl") }
        .ifBlank {
            if (id > 0) "${baseUrl.trimEnd('/')}/cover/$id.jpg?type=main" else ""
        }
    val coverUrl = normalizeAsmrOneUrl(rawCover, baseUrl)

    return AsmrOneCloudWork(
        id = id,
        rjCode = rjCode,
        title = title.ifBlank { rjCode },
        circle = circle,
        cvs = cvs,
        coverUrl = coverUrl,
        progress = obj.optString("progress").takeIf(String::isNotBlank),
        userRating = obj.optInt("userRating")?.takeIf { it in 1..5 },
        reviewText = obj.optString("review_text"),
        durationSeconds = obj.optInt("duration") ?: 0,
        hasSubtitle = obj.optBoolean("has_subtitle") ?: false,
        releaseDate = obj.optString("release")
    )
}

internal fun parseAsmrOnePlaylistsPage(
    raw: String,
    baseUrl: String = Asmr200Api.BASE_URL,
    defaultPage: Int = 1,
    defaultPageSize: Int = 50
): AsmrOnePlaylistsPage {
    val root = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull()
        ?: return AsmrOnePlaylistsPage(emptyList(), AsmrOnePagination(defaultPage, defaultPageSize, 0))
    val arr = root.getAsJsonArray("playlists")
    val playlists = arr?.mapNotNull { el ->
        val obj = el.takeIf(JsonElement::isJsonObject)?.asJsonObject ?: return@mapNotNull null
        val id = obj.optString("id")
        if (id.isBlank()) return@mapNotNull null
        val rawName = obj.optString("name")
        val displayName = translateSystemPlaylistName(rawName)
        val rawCover = obj.optString("mainCoverUrl")
            .ifBlank { obj.optString("latestWorkID").takeIf(String::isNotBlank)?.let { "${baseUrl.trimEnd('/')}/cover/$it.jpg?type=main" }.orEmpty() }
            .ifBlank { obj.optInt("latestWorkID")?.takeIf { it > 0 }?.let { "${baseUrl.trimEnd('/')}/cover/$it.jpg?type=main" }.orEmpty() }
        AsmrOneCloudPlaylist(
            id = id,
            name = displayName,
            description = obj.optString("description"),
            worksCount = obj.optInt("works_count") ?: obj.optInt("worksCount") ?: 0,
            privacy = obj.optInt("privacy") ?: 0,
            userName = obj.optString("user_name").ifBlank { obj.optString("userName") },
            coverUrl = normalizeAsmrOneUrl(rawCover, baseUrl),
            exist = obj.optBoolean("exist") ?: false
        )
    }.orEmpty()
    val pagObj = root.get("pagination")?.takeIf(JsonElement::isJsonObject)?.asJsonObject
    val pagination = AsmrOnePagination(
        currentPage = pagObj?.optInt("currentPage") ?: pagObj?.optInt("page") ?: defaultPage,
        pageSize = pagObj?.optInt("pageSize") ?: defaultPageSize,
        totalCount = pagObj?.optInt("totalCount") ?: playlists.size
    )
    return AsmrOnePlaylistsPage(playlists = playlists, pagination = pagination)
}

internal fun translateSystemPlaylistName(rawName: String): String {
    val trimmed = rawName.trim()
    return when (trimmed) {
        "__SYS_PLAYLIST_MARKED" -> "我标记的作品"
        "__SYS_PLAYLIST_LIKED" -> "我喜欢的作品"
        else -> trimmed.ifBlank { "未命名歌单" }
    }
}

private fun normalizeAsmrOneUrl(raw: String, baseUrl: String): String {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return ""
    return when {
        trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
        trimmed.startsWith("//") -> "https:$trimmed"
        trimmed.startsWith("/") -> {
            val hostRoot = baseUrl.toHttpUrl().let { "${it.scheme}://${it.host}" }
            "$hostRoot$trimmed"
        }
        else -> trimmed
    }
}

private fun JsonObject.optString(key: String): String {
    val el = get(key) ?: return ""
    return if (el.isJsonPrimitive) el.asString.trim() else ""
}

private fun JsonObject.optInt(key: String): Int? {
    val el = get(key) ?: return null
    if (!el.isJsonPrimitive) return null
    return runCatching { el.asInt }.getOrNull()
}

private fun JsonObject.optBoolean(key: String): Boolean? {
    val el = get(key) ?: return null
    if (!el.isJsonPrimitive) return null
    val p = el.asJsonPrimitive
    return when {
        p.isBoolean -> p.asBoolean
        p.isNumber -> p.asInt != 0
        p.isString -> p.asString.equals("true", ignoreCase = true) || p.asString == "1"
        else -> null
    }
}
