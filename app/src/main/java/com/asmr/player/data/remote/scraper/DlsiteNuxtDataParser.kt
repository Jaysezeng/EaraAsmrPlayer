package com.asmr.player.data.remote.scraper

import com.asmr.player.domain.model.AlbumTag
import com.asmr.player.util.DlsiteWorkNo
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.jsoup.nodes.Document
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal data class DlsiteNuxtGenre(
    val key: String,
    val name: String
)

internal data class DlsiteNuxtProduct(
    val productId: String,
    val workName: String,
    val makerName: String,
    val voiceActors: List<String>,
    val releaseDate: String,
    val ratingValue: Double?,
    val ratingCount: Int,
    val priceJpy: Int,
    val dlCount: Int,
    val genres: List<DlsiteNuxtGenre>,
    val mainImageUrl: String,
    val sampleImageUrls: List<String>,
    val description: String,
    val trialDownloadUrl: String,
    val originalWorkNo: String?,
    val parentWorkNo: String?,
    val japaneseEditionWorkNo: String?
)

internal fun parseDlsiteNuxtProduct(doc: Document, expectedWorkId: String? = null): DlsiteNuxtProduct? {
    val rawJson = doc.selectFirst("script#__NUXT_DATA__")?.data()?.trim().orEmpty()
    if (rawJson.isBlank()) return null
    return parseDlsiteNuxtProductJson(rawJson, expectedWorkId = expectedWorkId)
}

internal fun parseDlsiteNuxtProductJson(rawJson: String, expectedWorkId: String? = null): DlsiteNuxtProduct? {
    val pool = runCatching { JsonParser.parseString(rawJson) }.getOrNull()?.takeIf { it.isJsonArray }?.asJsonArray
        ?: return null
    if (pool.size() == 0) return null

    val resolver = NuxtDevalueResolver(pool)
    val root = resolver.resolve(0) as? Map<*, *> ?: return null
    val dataMap = root["data"] as? Map<*, *> ?: return null

    val normalizedExpected = expectedWorkId?.trim()?.uppercase().orEmpty()
    val productEntry = (if (normalizedExpected.isNotBlank()) dataMap["dlsite-product-$normalizedExpected"] else null)
        ?: dataMap.entries.firstOrNull { (k, _) ->
            (k as? String)?.startsWith("dlsite-product-", ignoreCase = true) == true
        }?.value
        ?: return null

    val entryMap = productEntry as? Map<*, *> ?: return null
    val product = entryMap["data"] as? Map<*, *> ?: return null

    val workName = product.stringValue("work_name")
    val productId = DlsiteWorkNo.normalizeWorkNo(product.stringValue("product_id"))
    if (workName.isBlank() && productId.isBlank()) return null

    val makerName = (product["maker"] as? Map<*, *>)?.stringValue("maker_name").orEmpty()

    val voiceActors = extractVoiceActors(product["creators"])

    val releaseDate = formatNuxtDate(product["release_date"])
        .ifBlank { formatNuxtDate(product["fixed_release_date"]) }
        .ifBlank { formatNuxtDate(product["scheduled_release_date"]) }
        .ifBlank { formatNuxtDate(product["announce_date"]) }

    val ratingMap = product["rating"] as? Map<*, *>
    val ratingValue = ratingMap?.doubleValue("average")
    val ratingCount = ratingMap?.intValue("count") ?: 0

    val currencyPrice = product["currency_price"] as? Map<*, *>
    val officialPrice = product["currency_official_price"] as? Map<*, *>
    val priceJpy = currencyPrice?.intValue("JPY")
        ?: officialPrice?.intValue("JPY")
        ?: 0

    val dlCount = product.intValue("dl_count") ?: 0

    val genres = extractGenres(product["genres"])

    val imageMain = product["image_main"] as? Map<*, *>
    val mainImageUrl = normalizeDlsiteProtocol(
        imageMain?.stringValue("original_url").orEmpty()
            .ifBlank { imageMain?.stringValue("resized_url").orEmpty() }
    )

    val sampleImageUrls = linkedSetOf<String>()
    (product["image_samples"] as? List<*>)?.forEach { item ->
        val m = item as? Map<*, *> ?: return@forEach
        val url = normalizeDlsiteProtocol(
            m.stringValue("original_url").ifBlank { m.stringValue("resized_url") }
        )
        if (url.isNotBlank()) sampleImageUrls.add(url)
    }
    (product["introductions"] as? List<*>)?.forEach sectionLoop@{ section ->
        val sectionMap = section as? Map<*, *> ?: return@sectionLoop
        (sectionMap["body"] as? List<*>)?.forEach bodyLoop@{ bodyItem ->
            val bodyMap = bodyItem as? Map<*, *> ?: return@bodyLoop
            val imageInfo = bodyMap["image_info"] as? Map<*, *> ?: return@bodyLoop
            val url = normalizeDlsiteProtocol(imageInfo.stringValue("url"))
            if (url.isNotBlank()) sampleImageUrls.add(url)
        }
    }

    val description = product.stringValue("description")
        .ifBlank { product.stringValue("short_introduction") }

    val trialsMap = (product["trials"] as? Map<*, *>) ?: (product["trials_touch"] as? Map<*, *>)
    val trialDownloadUrl = normalizeDlsiteProtocol(trialsMap?.stringValue("url").orEmpty())

    val translationInfo = product["translation_info"] as? Map<*, *>
    val originalWorkNo = DlsiteWorkNo.normalizeWorkNo(translationInfo?.stringValue("original_workno").orEmpty())
        .takeIf { it.isNotBlank() }
    val parentWorkNo = DlsiteWorkNo.normalizeWorkNo(translationInfo?.stringValue("parent_workno").orEmpty())
        .takeIf { it.isNotBlank() }
    val japaneseEditionWorkNo = extractJapaneseEditionWorkNo(product["language_editions"])
        ?: extractJapaneseEditionWorkNo(product["editions"])

    return DlsiteNuxtProduct(
        productId = productId,
        workName = workName,
        makerName = makerName,
        voiceActors = voiceActors,
        releaseDate = releaseDate,
        ratingValue = ratingValue,
        ratingCount = ratingCount,
        priceJpy = priceJpy,
        dlCount = dlCount,
        genres = genres,
        mainImageUrl = mainImageUrl,
        sampleImageUrls = sampleImageUrls.toList(),
        description = description,
        trialDownloadUrl = trialDownloadUrl,
        originalWorkNo = originalWorkNo,
        parentWorkNo = parentWorkNo,
        japaneseEditionWorkNo = japaneseEditionWorkNo
    )
}

internal fun DlsiteNuxtProduct.toAlbumTags(documentLanguage: String?): List<AlbumTag> {
    val language = documentLanguage?.trim()?.takeIf(String::isNotBlank)
    return genres.mapNotNull { genre ->
        val name = genre.name.trim().takeIf(String::isNotBlank) ?: return@mapNotNull null
        val key = genre.key.trim().takeIf(String::isNotBlank) ?: name
        AlbumTag(
            key = "dlsite:genre:$key",
            source = "dlsite",
            originalName = name,
            names = language?.let { mapOf(it to name) }.orEmpty()
        )
    }.distinctBy(AlbumTag::key)
}

private class NuxtDevalueResolver(private val pool: JsonArray) {
    private val cache = HashMap<Int, Any?>()
    private val visiting = HashSet<Int>()

    fun resolve(index: Int, depth: Int = 0): Any? {
        if (index < 0 || index >= pool.size() || depth > MAX_DEPTH) return null
        if (cache.containsKey(index)) return cache[index]
        if (!visiting.add(index)) return null
        val result = resolveElement(pool.get(index), depth)
        visiting.remove(index)
        cache[index] = result
        return result
    }

    private fun resolveElement(element: JsonElement?, depth: Int): Any? {
        if (element == null || element.isJsonNull) return null
        if (element.isJsonPrimitive) {
            val p = element.asJsonPrimitive
            return when {
                p.isBoolean -> p.asBoolean
                p.isNumber -> p.asNumber
                p.isString -> p.asString
                else -> null
            }
        }
        if (element.isJsonArray) {
            val arr = element.asJsonArray
            if (arr.size() >= 1 && arr.get(0).isJsonPrimitive && arr.get(0).asJsonPrimitive.isString) {
                val tag = arr.get(0).asString
                if (tag in DEVALUE_WRAPPER_TAGS && arr.size() == 2) {
                    val target = arr.get(1)
                    if (target.isJsonPrimitive && target.asJsonPrimitive.isNumber) {
                        return resolve(target.asInt, depth + 1)
                    }
                    return resolveElement(target, depth + 1)
                }
                if (tag == "EmptyRef" || tag == "EmptyShallowRef" || tag == "Null" || tag == "Undefined") {
                    return null
                }
                if (tag == "Date" && arr.size() == 2 && arr.get(1).isJsonPrimitive) {
                    return arr.get(1).asString
                }
                if (tag == "Set") {
                    return (1 until arr.size()).mapNotNull { i -> resolveRef(arr.get(i), depth + 1) }
                }
            }
            val list = ArrayList<Any?>(arr.size())
            for (i in 0 until arr.size()) {
                list.add(resolveRef(arr.get(i), depth + 1))
            }
            return list
        }
        if (element.isJsonObject) {
            val obj: JsonObject = element.asJsonObject
            val map = LinkedHashMap<String, Any?>(obj.size())
            for ((k, v) in obj.entrySet()) {
                map[k] = resolveRef(v, depth + 1)
            }
            return map
        }
        return null
    }

    private fun resolveRef(element: JsonElement?, depth: Int): Any? {
        if (element == null || element.isJsonNull) return null
        if (element.isJsonPrimitive && element.asJsonPrimitive.isNumber) {
            return resolve(element.asInt, depth + 1)
        }
        return resolveElement(element, depth + 1)
    }

    private companion object {
        const val MAX_DEPTH = 24
        val DEVALUE_WRAPPER_TAGS = setOf("ShallowReactive", "Reactive", "Ref", "ShallowRef")
    }
}

private fun extractVoiceActors(rawCreators: Any?): List<String> {
    val groups = rawCreators as? List<*> ?: return emptyList()
    val out = linkedSetOf<String>()
    groups.forEach { group ->
        val groupMap = group as? Map<*, *> ?: return@forEach
        val role = groupMap.stringValue("role")
        if (!role.equals("voice_by", ignoreCase = true) && !role.equals("voice", ignoreCase = true)) {
            return@forEach
        }
        (groupMap["creators"] as? List<*>)?.forEach { creator ->
            val name = (creator as? Map<*, *>)?.stringValue("name").orEmpty()
            if (name.isNotBlank()) out.add(name)
        }
    }
    return out.toList()
}

private fun extractGenres(rawGenres: Any?): List<DlsiteNuxtGenre> {
    val list = rawGenres as? List<*> ?: return emptyList()
    return list.mapNotNull { item ->
        val map = item as? Map<*, *> ?: return@mapNotNull null
        val name = map.stringValue("genre_name")
        if (name.isBlank()) return@mapNotNull null
        val key = map.stringValue("genre_key")
        DlsiteNuxtGenre(key = key, name = name)
    }
}

private fun extractJapaneseEditionWorkNo(rawEditions: Any?): String? {
    val list = rawEditions as? List<*> ?: return null
    for (item in list) {
        val map = item as? Map<*, *> ?: continue
        val langs = when (val rawLang = map["lang"]) {
            is List<*> -> rawLang.mapNotNull { it as? String }
            is String -> listOf(rawLang)
            else -> emptyList()
        }
        val label = map.stringValue("display_label").ifBlank { map.stringValue("label") }
        val isJapanese = langs.any { it.equals("JPN", ignoreCase = true) || it.equals("ja", ignoreCase = true) } ||
            label.contains("日本語") ||
            label.contains("日语") ||
            label.contains("日語") ||
            label.contains("Japanese", ignoreCase = true)
        if (!isJapanese) continue
        val workNo = DlsiteWorkNo.normalizeWorkNo(
            map.stringValue("product_id")
                .ifBlank { map.stringValue("workno") }
                .ifBlank { DlsiteWorkNo.extractWorkNo(map.stringValue("url")) }
        )
        if (workNo.isNotBlank()) return workNo
    }
    return null
}

private fun formatNuxtDate(raw: Any?): String {
    return when (raw) {
        is Number -> {
            val epochSeconds = raw.toLong()
            if (epochSeconds <= 0L) return ""
            val millis = if (epochSeconds > 10_000_000_000L) epochSeconds else epochSeconds * 1000L
            SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply {
                timeZone = TimeZone.getTimeZone("Asia/Tokyo")
            }.format(Date(millis))
        }
        is String -> {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return ""
            val m = Regex("""(\d{4})\D+(\d{1,2})\D+(\d{1,2})""").find(trimmed)
            if (m != null) {
                val y = m.groupValues[1]
                val mo = m.groupValues[2].padStart(2, '0')
                val d = m.groupValues[3].padStart(2, '0')
                "$y-$mo-$d"
            } else {
                parseEnglishReleaseDate(trimmed).orEmpty()
            }
        }
        else -> ""
    }
}

private fun normalizeDlsiteProtocol(url: String): String {
    val trimmed = url.trim()
    if (trimmed.isBlank()) return ""
    return when {
        trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
        trimmed.startsWith("//") -> "https:$trimmed"
        trimmed.startsWith("/") -> "https://www.dlsite.com$trimmed"
        else -> trimmed
    }
}

private fun Map<*, *>.stringValue(key: String): String =
    (this[key] as? String)?.trim().orEmpty()

private fun Map<*, *>.intValue(key: String): Int? = when (val v = this[key]) {
    is Number -> v.toInt()
    is String -> v.trim().replace(",", "").toDoubleOrNull()?.toInt()
    else -> null
}

private fun Map<*, *>.doubleValue(key: String): Double? = when (val v = this[key]) {
    is Number -> v.toDouble()
    is String -> v.trim().toDoubleOrNull()
    else -> null
}
