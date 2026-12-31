package com.booru.app.core.booru

import com.booru.app.core.model.BooruAuthException
import com.booru.app.core.model.BooruEngine
import com.booru.app.core.model.BooruException
import com.booru.app.core.model.CustomBooruSource
import com.booru.app.core.model.RemoteMedia
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject

internal fun JSONObject.optClean(name: String): String {
    if (isNull(name)) return ""
    val value = optString(name).trim()
    return if (value == "null") "" else value
}

internal object BooruResponseParser {
    private val TAG_SPLIT_REGEX = Regex("[\\s,]+")
    private val REALBOORU_SCORE_REGEX = Regex("""id=["']psc(\d+)["'][^>]*>\s*(-?\d+)""")
    private val XML_ATTR_REGEX = Regex("([A-Za-z0-9_]+)=\"([^\"]*)\"")
    private val XML_CHILD_REGEX = Regex("<([A-Za-z0-9_]+)>([^<]*)</\\1>")
    private val XML_POST_BLOCK_REGEX = Regex("<post(?:\\s([^>]*?))?(?:/>|>(.*?)</post>)", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    internal fun parseRealbooruPostScore(html: String, postId: String): Int? {
        for (match in REALBOORU_SCORE_REGEX.findAll(html)) {
            if (match.groupValues[1] == postId) {
                return match.groupValues[2].toIntOrNull()
            }
        }
        return null
    }


    internal fun parseSuccessBody(
        key: String,
        displayName: String,
        body: String,
        customBaseUrl: String,
        customSources: List<CustomBooruSource>
    ): List<RemoteMedia> {
        val trimmed = body.trim()
        if (trimmed.isNotEmpty() && !trimmed.startsWith("[") && !trimmed.startsWith("{") && !trimmed.startsWith("<")) {
            throw BooruException("Unexpected response from $displayName: ${BooruRepository.sanitizeErrorMessage(trimmed.take(80))}")
        }
        if (trimmed.startsWith("<") && !trimmed.contains("<posts", ignoreCase = true) && !trimmed.contains("<post ", ignoreCase = true)) {
            throw BooruException("Unexpected response from $displayName")
        }
        return parseResponse(key, trimmed, false, customBaseUrl, customSources)
    }

    internal fun parseResponse(
        key: String,
        body: String,
        noAi: Boolean,
        customBaseUrl: String = "",
        customSources: List<CustomBooruSource> = emptyList()
    ): List<RemoteMedia> {
        val trimmed = body.trim()
        if (trimmed.isEmpty() || trimmed == "[]" || trimmed == "{}") return emptyList()

        val jsonArray = extractJsonPosts(key, trimmed)
        val results = mutableListOf<RemoteMedia>()

        for (i in 0 until jsonArray.length()) {
            val o = jsonArray.optJSONObject(i) ?: continue
            val media = parseJsonPost(o, key, customBaseUrl, customSources, noAi)
            if (media != null) {
                results.add(media)
            }
        }

        return results
    }

    private fun extractJsonPosts(sourceKey: String, trimmed: String): JSONArray {
        return when {
            trimmed.startsWith("[") -> try {
                JSONArray(trimmed)
            } catch (e: org.json.JSONException) {
                throw BooruException("Invalid JSON response from $sourceKey", e)
            }
            trimmed.startsWith("{") -> {
                val obj = try {
                    JSONObject(trimmed)
                } catch (e: org.json.JSONException) {
                    throw BooruException("Invalid JSON response from $sourceKey", e)
                }
                obj.optJSONArray("post")
                    ?: obj.optJSONArray("posts")
                    ?: obj.optJSONArray("images")
                    ?: obj.optJSONArray("data")
                    ?: if (obj.has("@attributes")) {
                        JSONArray()
                    } else if (!obj.optBoolean("success", true) || obj.has("error") || obj.has("message") || obj.has("reason")) {
                        val msg = obj.optClean("message")
                            .ifBlank { obj.optClean("reason") }
                            .ifBlank { obj.optClean("error") }
                            .ifBlank { "Invalid post response" }
                        val lowerMsg = msg.lowercase()
                        if (lowerMsg.contains("access denied") ||
                            lowerMsg.contains("authentication") ||
                            lowerMsg.contains("unauthorized") ||
                            lowerMsg.contains("invalid api") ||
                            lowerMsg.contains("missing api") ||
                            lowerMsg.contains("login")
                        ) {
                            throw BooruAuthException(sourceKey = sourceKey, statusCode = 401, message = msg)
                        }
                        throw BooruException(msg)
                    } else {
                        JSONArray()
                    }
            }
            trimmed.startsWith("<") -> xmlPostsToJson(trimmed)
            else -> JSONArray()
        }
    }

    private fun xmlPostsToJson(xml: String): JSONArray {
        val arr = JSONArray()
        for (m in XML_POST_BLOCK_REGEX.findAll(xml)) {
            val o = JSONObject()
            val attrGroup = m.groupValues[1]
            if (attrGroup.isNotBlank()) {
                for (a in XML_ATTR_REGEX.findAll(attrGroup)) {
                    o.put(a.groupValues[1], unescapeXml(a.groupValues[2]))
                }
            }
            val bodyGroup = m.groupValues[2]
            if (bodyGroup.isNotBlank()) {
                for (c in XML_CHILD_REGEX.findAll(bodyGroup)) {
                    o.put(c.groupValues[1], unescapeXml(c.groupValues[2].trim()))
                }
            }
            if (o.length() > 0) arr.put(o)
        }
        return arr
    }

    private fun unescapeXml(value: String): String =
        if (value.contains('&')) org.jsoup.parser.Parser.unescapeEntities(value, true) else value

    private fun extractRatingCode(o: JSONObject, danbooruRatings: Boolean = false): String {
        val raw = o.optString("rating").lowercase().trim()
        if (danbooruRatings && (raw == "s" || raw == "sensitive")) return "questionable"
        return when (raw) {
            "s", "safe", "general", "g" -> "safe"
            "q", "questionable", "sensitive" -> "questionable"
            "e", "explicit" -> "explicit"
            else -> "u"
        }
    }

    private fun extractTags(o: JSONObject): String {
        val seeded = HashMap<String, Int>()
        val tagNamesArr = o.optJSONArray("tag_names")
        val tagsArr = o.optJSONArray("tags")
        if (tagsArr != null) {
            val fromObjects = mutableListOf<String>()
            for (j in 0 until tagsArr.length()) {
                val entry = tagsArr.optJSONObject(j)
                if (entry != null) {
                    val name = entry.optClean("tagName").ifBlank { entry.optClean("name") }
                    if (name.isNotBlank()) {
                        fromObjects.add(name)
                        val mapped = when (entry.optInt("type", -1)) {
                            0 -> 0
                            1 -> 1
                            2, 3 -> 3
                            4 -> 4
                            5, 8, 9 -> 5
                            else -> -1
                        }
                        if (mapped >= 0) seeded[name.lowercase()] = mapped
                    }
                } else {
                    val s = tagsArr.optString(j).trim()
                    if (s.isNotBlank()) fromObjects.add(s)
                }
            }
            if (seeded.isNotEmpty()) com.booru.app.core.tags.TagCategoryCache.seed(seeded)
            if (tagNamesArr != null && tagNamesArr.length() > 0) {
                val names = ArrayList<String>(tagNamesArr.length())
                for (j in 0 until tagNamesArr.length()) {
                    val t = tagNamesArr.optString(j).trim()
                    if (t.isNotBlank()) names.add(t)
                }
                if (names.isNotEmpty()) return names.joinToString(" ")
            }
            if (fromObjects.isNotEmpty()) return fromObjects.joinToString(" ")
        }
        if (tagNamesArr != null && tagNamesArr.length() > 0) {
            val names = ArrayList<String>(tagNamesArr.length())
            for (j in 0 until tagNamesArr.length()) {
                val t = tagNamesArr.optString(j).trim()
                if (t.isNotBlank()) names.add(t)
            }
            if (names.isNotEmpty()) return names.joinToString(" ")
        }
        val tagsObj = o.optJSONObject("tags")
        if (tagsObj != null) {
            val tagList = mutableListOf<String>()
            val tagKeys = tagsObj.keys()
            while (tagKeys.hasNext()) {
                val cat = tagKeys.next()
                val mappedCat = when (cat.lowercase()) {
                    "artist" -> 1
                    "copyright" -> 3
                    "character" -> 4
                    "meta" -> 5
                    "general", "species" -> 0
                    else -> -1
                }
                val catArray = tagsObj.optJSONArray(cat)
                if (catArray != null) {
                    for (j in 0 until catArray.length()) {
                        val t = catArray.optString(j)
                        if (t.isNotBlank()) {
                            tagList.add(t)
                            if (mappedCat >= 0) seeded[t.lowercase()] = mappedCat
                        }
                    }
                }
            }
            if (seeded.isNotEmpty()) com.booru.app.core.tags.TagCategoryCache.seed(seeded)
            return tagList.joinToString(" ")
        }
        fun seedTypedString(field: String, cat: Int) {
            val raw = o.optClean(field)
            if (raw.isBlank()) return
            for (t in raw.split(TAG_SPLIT_REGEX)) {
                val clean = t.trim().lowercase()
                if (clean.isNotBlank()) seeded[clean] = cat
            }
        }
        seedTypedString("tag_string_artist", 1)
        seedTypedString("tag_string_copyright", 3)
        seedTypedString("tag_string_character", 4)
        seedTypedString("tag_string_meta", 5)
        if (seeded.isNotEmpty()) com.booru.app.core.tags.TagCategoryCache.seed(seeded)
        return o.optClean("tags")
            .ifBlank { o.optClean("tag_string") }
            .ifBlank { o.optClean("tag_string_general") }
    }

    private fun parseJsonPost(
        o: JSONObject,
        key: String,
        customBaseUrl: String,
        customSources: List<CustomBooruSource>,
        noAi: Boolean
    ): RemoteMedia? {
        val tags = extractTags(o).trim().let { if (it.contains('&')) org.jsoup.parser.Parser.unescapeEntities(it, false) else it }
        if (noAi && com.booru.app.core.filter.AiFilter.isAiGeneratedPost(tags)) {
            return null
        }

        val customSource = customSources.find { it.id == key || it.key == key }
        val isE621 = customBaseUrl.contains("e621") || customBaseUrl.contains("e926")
        val usesDanbooruRatings = customSource?.engine == BooruEngine.DANBOORU && !isE621
        val ratingCode = extractRatingCode(o, usesDanbooruRatings)
        val fileObj = o.optJSONObject("file")
        var fileUrl = o.optClean("file_url")
            .ifBlank { o.optClean("fileUrl") }
            .ifBlank { o.optClean("jpeg_url") }
            .ifBlank { o.optClean("high_res_url") }
            .ifBlank { fileObj?.optClean("url") ?: "" }

        val id = o.optClean("id")
        val directory = o.optClean("directory")
        val image = o.optClean("image")
        val hash = o.optClean("hash")
            .ifBlank { fileObj?.optClean("md5") ?: "" }
            .ifBlank { o.optClean("md5") }
        val baseImgName = image.substringBeforeLast(".")

        if (fileUrl.isBlank() && directory.isNotBlank() && image.isNotBlank()) {
            val host = when (key) {
                "safebooru" -> "https://safebooru.org"
                "gelbooru"  -> "https://gelbooru.com"
                "rule34"    -> "https://api-cdn.rule34.xxx"
                "tbib"      -> "https://tbib.org"
                else        -> ""
            }
            if (host.isNotBlank()) {
                fileUrl = "$host/images/$directory/$image"
            } else if (customSource?.engine == BooruEngine.GELBOORU && customBaseUrl.isNotBlank()) {
                fileUrl = "${customBaseUrl.trimEnd('/')}/images/$directory/$image"
            }
        }

        val baseSiteUrl = customBaseUrl.ifBlank {
            when (key) {
                "safebooru" -> "https://safebooru.org"
                "gelbooru" -> "https://gelbooru.com"
                "rule34" -> "https://api-cdn.rule34.xxx"
                "tbib" -> "https://tbib.org"
                "realbooru" -> "https://realbooru.com"
                "yande" -> "https://yande.re"
                "konachan" -> "https://konachan.com"
                "sankaku" -> "https://chan.sankakucomplex.com"
                else -> ""
            }
        }
        val baseHttpUrl = baseSiteUrl.takeIf { it.isNotBlank() }?.toHttpUrlOrNull()

        fun resolveHttpMediaUrl(raw: String): String {
            val trimmedUrl = raw.trim()
            if (trimmedUrl.isBlank() || trimmedUrl == "null") return ""
            val candidate = if (trimmedUrl.startsWith("//")) "https:$trimmedUrl" else trimmedUrl
            val parsed = candidate.toHttpUrlOrNull() ?: baseHttpUrl?.resolve(candidate) ?: return ""
            if (!parsed.isHttps && parsed.scheme != "http") return ""
            if (customSource != null && !parsed.isHttps) return ""
            return parsed.toString()
        }

        val isDeletedE621 = isE621 && o.optJSONObject("flags")?.optBoolean("deleted", false) == true
        if (isDeletedE621) return null

        if (fileUrl.isBlank() && hash.length >= 4 && isE621 && fileObj?.has("url") != true) {
            val ext = fileObj?.optClean("ext")?.ifBlank { null } ?: "jpg"
            fileUrl = "https://static1.e621.net/data/${hash.take(2)}/${hash.substring(2, 4)}/$hash.$ext"
        }

        if (fileUrl.isBlank() ||
            fileUrl == "null" ||
            fileUrl.endsWith("/") ||
            fileUrl.endsWith("//") ||
            fileUrl.contains("/images//") ||
            fileUrl.contains("/thumbnails//") ||
            fileUrl.contains("/samples//")
        ) {
            return null
        }

        fileUrl = resolveHttpMediaUrl(fileUrl)
        if (fileUrl.isBlank()) return null

        val cleanFile = fileUrl.substringBefore("?").lowercase()
        val isGif = cleanFile.endsWith(".gif") || image.substringBefore("?").lowercase().endsWith(".gif") || (fileObj?.optString("ext")?.lowercase() == "gif") || (o.optClean("file_ext").lowercase() == "gif")

        val previewObj = o.optJSONObject("preview")
        var preview = o.optClean("preview_url")
            .ifBlank { o.optClean("previewUrl") }
            .ifBlank { o.optClean("preview_file_url") }
            .ifBlank { previewObj?.optClean("url") ?: "" }

        if (preview.isBlank() && directory.isNotBlank() && image.isNotBlank()) {
            val host = when (key) {
                "safebooru" -> "https://safebooru.org"
                "gelbooru"  -> "https://img3.gelbooru.com"
                "rule34"    -> "https://api-cdn.rule34.xxx"
                "tbib"      -> "https://tbib.org"
                else        -> ""
            }
            if (host.isNotBlank()) {
                preview = "$host/thumbnails/$directory/thumbnail_$baseImgName.jpg"
            } else if (customSource?.engine == BooruEngine.GELBOORU && customBaseUrl.isNotBlank()) {
                preview = "${customBaseUrl.trimEnd('/')}/thumbnails/$directory/thumbnail_$baseImgName.jpg"
            }
        }

        if (preview.isBlank() && hash.length >= 4 && isE621) {
            preview = "https://static1.e621.net/data/preview/${hash.take(2)}/${hash.substring(2, 4)}/$hash.jpg"
        }

        preview = resolveHttpMediaUrl(preview)

        val sampleObj = o.optJSONObject("sample")
        var sample = o.optClean("sample_url")
            .ifBlank { o.optClean("sampleUrl") }
            .ifBlank { o.optClean("large_file_url") }
            .ifBlank { sampleObj?.optClean("url") ?: "" }

        if (isGif) {
            sample = fileUrl
        }

        val hasSample = o.optBoolean("sample", false) || o.optInt("sample", 0) == 1 || (sampleObj?.optBoolean("has", false) == true)
        if (sample.isBlank() && hasSample && directory.isNotBlank() && image.isNotBlank()) {
            val host = when (key) {
                "safebooru" -> "https://safebooru.org"
                "rule34"    -> "https://api-cdn.rule34.xxx"
                "gelbooru"  -> "https://img3.gelbooru.com"
                "tbib"      -> "https://tbib.org"
                else        -> ""
            }
            if (host.isNotBlank()) {
                sample = "$host/samples/$directory/sample_$baseImgName.jpg"
            } else if (customSource?.engine == BooruEngine.GELBOORU && customBaseUrl.isNotBlank()) {
                sample = "${customBaseUrl.trimEnd('/')}/samples/$directory/sample_$baseImgName.jpg"
            }
        }

        sample = resolveHttpMediaUrl(sample)

        if (sample.isBlank() || sample == "null") {
            sample = fileUrl
        }

        if (preview.isBlank() || preview == "null" || preview.endsWith("/") || preview.contains("thumbnail_.jpg") || preview.contains("/thumbnails//")) {
            preview = sample
        }

        val scoreObj = o.optJSONObject("score")
        val score = scoreObj?.optInt("total", 0)
            ?: if (o.has("score")) o.optInt("score", 0)
            else maxOf(o.optInt("fav_count", 0), o.optInt("total_score", 0))

        val width = fileObj?.optInt("width", 0)?.takeIf { it > 0 }
            ?: o.optInt("width", 0).takeIf { it > 0 }
            ?: o.optInt("image_width", 0)
        val height = fileObj?.optInt("height", 0)?.takeIf { it > 0 }
            ?: o.optInt("height", 0).takeIf { it > 0 }
            ?: o.optInt("image_height", 0)

        val createdAtObj = o.optJSONObject("created_at")
        val createdAt: Long =
            createdAtObj?.optLong("s", 0L)?.takeIf { it > 0L }
                ?: (if (o.has("created_at")) TimestampParser.parseToEpochSeconds(o.opt("created_at")).takeIf { it > 0L } else null)
                ?: (if (o.has("change")) TimestampParser.parseToEpochSeconds(o.opt("change")).takeIf { it > 0L } else null)
                ?: (if (o.has("date")) TimestampParser.parseToEpochSeconds(o.opt("date")).takeIf { it > 0L } else null)
                ?: 0L

        val resolvedSourceId = customSource?.id ?: key

        return RemoteMedia(
            id = id,
            url = fileUrl,
            preview = preview,
            sample = sample,
            tags = tags,
            score = score,
            source = BooruRepository.getSourceDisplayName(key, customSources),
            rating = ratingCode,
            width = width,
            height = height,
            createdAt = createdAt,
            sourceId = resolvedSourceId
        )
    }
}
