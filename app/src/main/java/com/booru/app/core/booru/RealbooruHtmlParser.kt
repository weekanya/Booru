package com.booru.app.core.booru

import com.booru.app.core.filter.AiFilter
import com.booru.app.core.model.Rating
import com.booru.app.core.model.RemoteMedia
import com.booru.app.feature.explore.WHITESPACE_REGEX
import org.jsoup.Jsoup

object RealbooruHtmlParser {
    private val ID_REGEX = Regex("(?:[?&]|^)id=(\\d+)")
    private val EXT_REGEX = Regex("\\.[a-zA-Z0-9]+$")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp")

    fun parse(html: String, noAi: Boolean): List<RemoteMedia> {
        if (html.isBlank()) return emptyList()

        val doc = Jsoup.parse(html)
        val thumbElements = doc.select(".thumb")
        val results = mutableListOf<RemoteMedia>()

        for (thumb in thumbElements) {
            val link = thumb.selectFirst("a") ?: continue
            val img = thumb.selectFirst("img") ?: continue

            val href = link.attr("href")
            val id = ID_REGEX.find(href)?.groupValues?.getOrNull(1)?.trim() ?: ""
            if (id.isBlank()) continue

            val rawSrc = img.attr("src").trim()
            val thumbSrc = if (rawSrc.isBlank() || rawSrc.startsWith("data:", ignoreCase = true)) {
                img.attr("data-src").trim()
            } else {
                rawSrc
            }
            if (thumbSrc.isBlank() || thumbSrc.startsWith("data:", ignoreCase = true)) continue

            val previewUrl = when {
                thumbSrc.startsWith("//") -> "https:$thumbSrc"
                thumbSrc.startsWith("/") -> "https://realbooru.com$thumbSrc"
                thumbSrc.startsWith("http://") -> thumbSrc.replaceFirst("http://", "https://")
                thumbSrc.startsWith("https://") -> thumbSrc
                else -> "https://realbooru.com/$thumbSrc"
            }
            val previewQuery = if (previewUrl.contains('?')) "?" + previewUrl.substringAfter('?') else ""
            val previewPath = previewUrl.substringBefore('?').substringBefore('#')

            val rawTags = img.attr("title").ifBlank { img.attr("alt") }.trim()

            val tagTokens = if (rawTags.contains(", ") || (rawTags.contains(",") && !rawTags.contains(" "))) {
                rawTags.split(",")
                    .map { it.trim().replace(WHITESPACE_REGEX, "_").removeSuffix(",").removePrefix(",").trim() }
                    .filter { it.isNotBlank() }
            } else {
                rawTags.split(WHITESPACE_REGEX)
                    .map { it.trim().removeSuffix(",").removePrefix(",").trim() }
                    .filter { it.isNotBlank() }
            }

            val tags = tagTokens.joinToString(" ")

            if (noAi && AiFilter.isAiGeneratedPost(tags)) {
                continue
            }

            val thumbClass = thumb.className().lowercase()
            val linkClass = link.className().lowercase()
            val imgClass = img.className().lowercase()
            val dataType = thumb.attr("data-type").lowercase()
            val dataExt = thumb.attr("data-ext").trim().lowercase().removePrefix(".")

            val isVideo = dataType == "video" ||
                    dataExt == "mp4" ||
                    dataExt == "webm" ||
                    thumbClass.contains("video") ||
                    thumbClass.contains("webm") ||
                    linkClass.contains("video") ||
                    imgClass.contains("video") ||
                    previewPath.endsWith(".webm", ignoreCase = true) ||
                    previewPath.endsWith(".mp4", ignoreCase = true) ||
                    tagTokens.any { t ->
                        val l = t.lowercase()
                        l == "video" || l == "webm" || l == "mp4"
                    }

            val isGif = !isVideo && (
                    previewPath.endsWith(".gif", ignoreCase = true) ||
                    dataExt == "gif" ||
                    tagTokens.any { t ->
                        val l = t.lowercase()
                        l == "gif" || l == "animated_gif"
                    }
            )

            val isWebm = isVideo && (dataExt == "webm" || thumbClass.contains("webm") || linkClass.contains("webm") || imgClass.contains("webm") || tagTokens.any { it.equals("webm", ignoreCase = true) } || previewPath.endsWith(".webm", ignoreCase = true))

            val directFileAttr = thumb.attr("data-file-url")
                .ifBlank { thumb.attr("data-original") }
                .ifBlank { link.attr("data-file-url") }
                .ifBlank { link.attr("data-original") }
                .ifBlank { img.attr("data-file-url") }
                .ifBlank { img.attr("data-original") }
                .trim()

            val directUrl = when {
                directFileAttr.startsWith("//") -> "https:$directFileAttr"
                directFileAttr.startsWith("/") -> "https://realbooru.com$directFileAttr"
                directFileAttr.startsWith("http://") -> directFileAttr.replaceFirst("http://", "https://")
                directFileAttr.startsWith("https://") -> directFileAttr
                else -> ""
            }

            val targetExt = when {
                isVideo -> if (isWebm) "webm" else "mp4"
                isGif -> "gif"
                dataExt in IMAGE_EXTENSIONS -> dataExt
                else -> "jpeg"
            }

            val originalUrl = if (directUrl.isNotBlank()) {
                directUrl
            } else {
                val replacedPath = previewPath
                    .replace("/thumbnails/", "/images/")
                    .replace("/thumbnail_", "/")
                val withExt = if (targetExt.isNotBlank()) {
                    replacedPath.replace(EXT_REGEX, ".$targetExt")
                } else {
                    replacedPath
                }
                withExt + previewQuery
            }

            val sampleUrl = if (isVideo) {
                previewPath
                    .replace("/thumbnails/", "/images/")
                    .replace("/thumbnail_", "/")
                    .replace(EXT_REGEX, ".jpg") + previewQuery
            } else {
                previewPath
                    .replace("/thumbnails/", "/samples/")
                    .replace("/thumbnail_", "/sample_") + previewQuery
            }

            val scoreAttr = thumb.attr("data-score").toIntOrNull() ?: 0
            val dateRaw = thumb.attr("data-posted").ifBlank { thumb.attr("data-time") }
            val createdAt = TimestampParser.parseToEpochSeconds(dateRaw)

            val parsedRating = extractRating(tagTokens, thumb.attr("data-rating"))

            results.add(
                RemoteMedia(
                    id = id,
                    url = originalUrl,
                    preview = previewUrl,
                    sample = sampleUrl,
                    tags = tags,
                    score = scoreAttr,
                    source = "Realbooru",
                    rating = parsedRating.code,
                    createdAt = createdAt,
                    sourceId = "realbooru"
                )
            )
        }

        return results
    }

    private fun extractRating(tagTokens: List<String>, dataRating: String): Rating {
        if (dataRating.isNotBlank()) {
            val fromData = Rating.fromString(dataRating)
            if (fromData != Rating.UNKNOWN) return fromData
        }
        for (token in tagTokens) {
            val lower = token.lowercase()
            when {
                lower == "rating:s" || lower == "rating:safe" || lower == "rating:g" || lower == "rating:general" -> return Rating.SAFE
                lower == "rating:q" || lower == "rating:questionable" || lower == "rating:sensitive" -> return Rating.QUESTIONABLE
                lower == "rating:e" || lower == "rating:explicit" -> return Rating.EXPLICIT
            }
        }
        return Rating.UNKNOWN
    }
}
