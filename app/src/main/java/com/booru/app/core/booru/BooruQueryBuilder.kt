package com.booru.app.core.booru

import com.booru.app.core.filter.AiFilter
import com.booru.app.core.filter.FurryFilter
import com.booru.app.core.model.BooruEngine
import com.booru.app.core.model.ContentType
import com.booru.app.core.model.CustomBooruSource
import com.booru.app.core.model.SortOrder

internal object BooruQueryBuilder {
    private const val DANBOORU_FREE_TAG_LIMIT = 2
    private const val SANKAKU_FREE_TAG_LIMIT = 4
    private const val KONACHAN_TAG_LIMIT = 8
    private const val MAX_BLACKLIST_QUERY_TAGS = 10
    private val BLACKLIST_QUERY_SOURCES = setOf("rule34", "realbooru", "safebooru", "tbib", "yande", "konachan")
    private val TAG_SPLIT_REGEX = Regex("[\\s,]+")

    private fun normalizeUserTags(userTags: String): String {
        return userTags
            .split(TAG_SPLIT_REGEX)
            .map { it.trim().removeSuffix(",").removePrefix(",").trim() }
            .filter { it.isNotBlank() }
            .joinToString(" ")
    }

    internal fun buildTagQuery(
        userTags: String,
        safe: Boolean,
        excludeSafe: Boolean,
        noAi: Boolean,
        key: String,
        sortOrder: SortOrder,
        customSources: List<CustomBooruSource> = emptyList(),
        contentTypes: Set<ContentType> = emptySet(),
        popular: Boolean = false,
        excludeTags: Collection<String> = emptyList(),
        minScore: Int = 0,
        excludeFurry: Boolean = false
    ): String {
        val parts = mutableListOf<String>()
        val optional = mutableListOf<String>()

        val cleaned = normalizeUserTags(userTags)
        val cleanedTokens = cleaned.split(' ').filter { it.isNotBlank() }.toSet()
        val cleanedTokensLower = cleanedTokens.mapTo(HashSet()) { it.lowercase() }
        if (cleaned.isNotBlank()) {
            parts.add(cleaned)
        }

        val custom = customSources.find { it.id == key || it.key == key }
        val isE621Custom = custom != null && (custom.cleanBaseUrl.contains("e621") || custom.cleanBaseUrl.contains("e926"))

        if (contentTypes.isNotEmpty()) {
            val wantsPhotos = contentTypes.contains(ContentType.PHOTOS)
            val wantsVideos = contentTypes.contains(ContentType.VIDEOS)
            val wantsGifs = contentTypes.contains(ContentType.GIFS)
            val hasUserFileType = cleanedTokensLower.any { it.startsWith("file_type:") || it.startsWith("-file_type:") }
            val sankakuCanAddTag = key != "sankaku" || cleanedTokensLower.count { token ->
                !token.startsWith("rating:") && !token.startsWith("-rating:") &&
                    !token.startsWith("order:") && !token.startsWith("threshold:")
            } < SANKAKU_FREE_TAG_LIMIT

            if (wantsGifs && !wantsVideos && !wantsPhotos) {
                if ("animated" !in cleanedTokensLower && "animated_gif" !in cleanedTokensLower) {
                    when (key) {
                        "rule34", "gelbooru", "realbooru" -> {
                            parts.add("animated")
                            if ("-video" !in cleanedTokensLower) parts.add("-video")
                        }
                        "sankaku" -> if (!hasUserFileType && sankakuCanAddTag) parts.add("file_type:gif")
                        "safebooru", "tbib" -> parts.add("animated")
                        else -> if (custom != null) parts.add("animated")
                    }
                }
            } else if (wantsVideos && !wantsGifs && !wantsPhotos) {
                val videoTag = when {
                    custom?.engine == BooruEngine.DANBOORU -> if (isE621Custom) "webm" else "video"
                    else -> "video"
                }
                if (videoTag !in cleanedTokensLower && "video" !in cleanedTokensLower) {
                    when (key) {
                        "rule34", "gelbooru", "realbooru" -> parts.add("video")
                        "sankaku" -> if (!hasUserFileType && sankakuCanAddTag) parts.add("file_type:video")
                        else -> if (custom != null) parts.add(videoTag)
                    }
                }
            } else if (wantsPhotos && !wantsVideos && !wantsGifs) {
                when (key) {
                    "rule34", "gelbooru", "tbib", "realbooru" -> {
                        if ("-video" !in cleanedTokensLower) parts.add("-video")
                        if ("-animated" !in cleanedTokensLower) parts.add("-animated")
                    }
                    "sankaku" -> {
                        if (!hasUserFileType && sankakuCanAddTag) parts.add("file_type:image")
                    }
                    "safebooru" -> {
                        if ("-animated" !in cleanedTokensLower) parts.add("-animated")
                    }
                    else -> {
                        if (custom != null) {
                            if ("-video" !in cleanedTokensLower) parts.add("-video")
                            if ("-animated" !in cleanedTokensLower) parts.add("-animated")
                        }
                    }
                }
            } else if (wantsVideos && wantsGifs && !wantsPhotos) {
                if ("animated" !in cleanedTokensLower) {
                    when (key) {
                        "rule34", "gelbooru", "safebooru", "tbib", "realbooru" -> parts.add("animated")
                        "sankaku" -> if (!hasUserFileType && sankakuCanAddTag) parts.add("animated")
                        else -> if (custom != null) parts.add("animated")
                    }
                }
            }
        }

        val hasUserRating = cleanedTokensLower.any { it.startsWith("rating:") || it.startsWith("-rating:") }
        if (safe && !hasUserRating) {
            if (custom != null) {
                when (custom.engine) {
                    BooruEngine.MOEBOORU -> parts.add("rating:s")
                    BooruEngine.GELBOORU -> parts.add("rating:general")
                    BooruEngine.DANBOORU -> {
                        if (isE621Custom) {
                            parts.add("rating:s")
                        } else {
                            parts.add("rating:g")
                        }
                    }
                }
            } else {
                when (key) {
                    "yande", "konachan", "sankaku" -> parts.add("rating:s")
                    "gelbooru"          -> parts.add("rating:general")
                    "rule34", "tbib" -> parts.add("rating:safe")
                    "safebooru"         -> Unit
                }
            }
        } else if (excludeSafe && !hasUserRating) {
            if (custom != null) {
                when (custom.engine) {
                    BooruEngine.MOEBOORU -> parts.add("-rating:s")
                    BooruEngine.GELBOORU -> parts.add("-rating:general")
                    BooruEngine.DANBOORU -> {
                        if (isE621Custom) {
                            parts.add("-rating:s")
                        } else {
                            parts.add("-rating:g")
                        }
                    }
                }
            } else {
                when (key) {
                    "yande", "konachan", "sankaku" -> parts.add("-rating:s")
                    "gelbooru"          -> parts.add("-rating:general")
                    "rule34", "tbib" -> parts.add("-rating:safe")
                    "safebooru"         -> Unit
                }
            }
        }

        val isStrictTagLimit = key == "gelbooru" || key == "sankaku"
        val hasUserScore = cleanedTokensLower.any { it.startsWith("score:") || it.startsWith("threshold:") }

        if (!hasUserScore) {
            if (minScore > 0) {
                if (key == "sankaku" && custom == null) {
                    parts.add("threshold:${sankakuThreshold(minScore)}")
                } else {
                    parts.add("score:>=$minScore")
                }
            } else if (popular) {
                if (key == "sankaku" && custom == null) {
                    parts.add("threshold:3")
                } else {
                    popularScoreThreshold(key, custom)?.let { parts.add("score:>=$it") }
                }
            }
        }

        if (noAi && !isStrictTagLimit) {
            for (queryTag in com.booru.app.core.filter.AiFilter.EXCLUDE_QUERY_TAGS) {
                val positiveTag = queryTag.removePrefix("-")
                if (queryTag !in cleanedTokensLower && positiveTag !in cleanedTokensLower) {
                    optional.add(queryTag)
                }
            }
        }

        if (excludeFurry && !isStrictTagLimit && cleanedTokensLower.none { com.booru.app.core.filter.FurryFilter.isFurryTag(it) }) {
            for (queryTag in com.booru.app.core.filter.FurryFilter.EXCLUDE_QUERY_TAGS) {
                if (queryTag !in cleanedTokensLower && queryTag.removePrefix("-") !in cleanedTokensLower) {
                    optional.add(queryTag)
                }
            }
        }

        if (custom == null && key in BLACKLIST_QUERY_SOURCES) {
            excludeTags.asSequence()
                .map { it.trim().lowercase() }
                .filter { it.isNotBlank() && !it.any(Char::isWhitespace) && !it.contains('*') && !it.contains(':') && !it.startsWith("-") && it !in cleanedTokensLower }
                .map { "-$it" }
                .filter { it !in cleanedTokensLower && it !in optional }
                .distinct()
                .take(MAX_BLACKLIST_QUERY_TAGS)
                .forEach { optional.add(it) }
        }

        val hasUserSort = cleanedTokensLower.any { it.startsWith("sort:") || it.startsWith("order:") }
        val effectiveSortOrder = if (popular && minScore == 0 && sortOrder != SortOrder.RANDOM) SortOrder.NEWEST else sortOrder
        if (!hasUserSort) when (effectiveSortOrder) {
            SortOrder.SCORE -> {
                if (custom != null) {
                    when (custom.engine) {
                        BooruEngine.MOEBOORU, BooruEngine.DANBOORU -> parts.add("order:score")
                        BooruEngine.GELBOORU -> parts.add("sort:score:desc")
                    }
                } else {
                    when (key) {
                        "yande", "konachan" -> parts.add("order:score")
                        "sankaku" -> parts.add("order:popular")
                        "rule34", "tbib", "gelbooru", "safebooru", "realbooru" -> parts.add("sort:score:desc")
                    }
                }
            }
            SortOrder.RANDOM -> {
                if (custom != null) {
                    when (custom.engine) {
                        BooruEngine.MOEBOORU, BooruEngine.DANBOORU -> parts.add("order:random")
                        BooruEngine.GELBOORU -> parts.add("sort:random")
                    }
                } else {
                    when (key) {
                        "yande", "konachan", "sankaku" -> parts.add("order:random")
                        "rule34", "gelbooru", "safebooru", "realbooru", "tbib" -> parts.add("sort:random")
                    }
                }
            }
            SortOrder.NEWEST -> {
                if (custom != null) {
                    when (custom.engine) {
                        BooruEngine.MOEBOORU -> parts.add("order:id_desc")
                        BooruEngine.DANBOORU -> if (isE621Custom) parts.add("order:id_desc")
                        BooruEngine.GELBOORU -> parts.add("sort:id:desc")
                    }
                } else {
                    when (key) {
                        "yande", "konachan" -> parts.add("order:id_desc")
                        "sankaku" -> Unit
                        "rule34", "tbib", "realbooru", "safebooru" -> parts.add("sort:id:desc")
                        "gelbooru" -> if (parts.sumOf { part -> part.split(' ').count { it.isNotBlank() } } < 2) parts.add("sort:id:desc")
                    }
                }
            }
        }

        if (custom != null && custom.engine == BooruEngine.DANBOORU && !custom.cleanBaseUrl.contains("e621") && !custom.cleanBaseUrl.contains("e926")) {
            return limitDanbooruTags(cleaned, parts + optional)
        }

        val tagLimit = if (custom == null && key == "konachan") KONACHAN_TAG_LIMIT else Int.MAX_VALUE
        var tagCount = parts.sumOf { part -> part.split(' ').count { it.isNotBlank() } }
        for (extra in optional) {
            if (tagCount >= tagLimit) break
            parts.add(extra)
            tagCount++
        }

        return parts.joinToString(" ")
    }

    private fun sankakuThreshold(minScore: Int): Int = when {
        minScore >= 400 -> 5
        minScore >= 100 -> 4
        minScore >= 40 -> 3
        minScore >= 10 -> 2
        else -> 1
    }

    private fun popularScoreThreshold(key: String, custom: CustomBooruSource?): Int? = when {
        custom != null -> when (custom.engine) {
            BooruEngine.MOEBOORU -> 50
            BooruEngine.GELBOORU -> 20
            BooruEngine.DANBOORU -> null
        }
        key == "yande" || key == "konachan" || key == "rule34" || key == "gelbooru" -> 50
        key == "safebooru" || key == "realbooru" || key == "tbib" -> 20
        else -> null
    }

    private fun limitDanbooruTags(cleaned: String, parts: List<String>): String {
        val result = cleaned.split(' ').filter { it.isNotBlank() }.toMutableList()
        val extras = parts.drop(if (cleaned.isNotBlank()) 1 else 0)
            .sortedBy { e ->
                when {
                    e.startsWith("rating:") || e.startsWith("-rating:") -> 0
                    e.startsWith("order:") -> 1
                    else -> 2
                }
            }
        for (extra in extras) {
            if (result.size >= DANBOORU_FREE_TAG_LIMIT) break
            result.add(extra)
        }
        return result.joinToString(" ")
    }

}
