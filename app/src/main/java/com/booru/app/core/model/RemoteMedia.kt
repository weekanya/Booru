package com.booru.app.core.model

enum class Rating(val code: String) {
    SAFE("s"),
    QUESTIONABLE("q"),
    EXPLICIT("e"),
    UNKNOWN("u");

    companion object {
        fun fromString(value: String?): Rating {
            val v = value?.trim()?.lowercase() ?: return UNKNOWN
            return when (v) {
                "s", "safe", "g", "general" -> SAFE
                "q", "questionable", "sensitive" -> QUESTIONABLE
                "e", "explicit" -> EXPLICIT
                else -> UNKNOWN
            }
        }
    }
}

data class RemoteMedia(
    val url: String,
    val preview: String,
    val sample: String = "",
    val tags: String,
    val score: Int,
    val source: String,
    val rating: String = "u",
    val id: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val createdAt: Long = 0L,
    val sourceId: String = ""
) {
    val mediaKey: String
        get() = if (id.isNotBlank()) "${(sourceId.ifBlank { source }).lowercase().trim()}_$id" else url

    val contentKey: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        sequenceOf(url, sample, preview)
            .mapNotNull { raw ->
                val clean = raw.substringBefore('?').substringBefore('#')
                val fileName = clean.substringAfterLast('/')
                (MD5_PATTERN.find(fileName) ?: MD5_PATTERN.findAll(clean).lastOrNull())?.value?.lowercase()
            }
            .firstOrNull()
            ?.let { "md5:$it" }
            ?: mediaKey
    }

    val ratingType: Rating
        get() = Rating.fromString(rating)

    val isSafe: Boolean
        get() = ratingType == Rating.SAFE

    val isExplicit: Boolean
        get() = ratingType == Rating.EXPLICIT

    val isUnknownRating: Boolean
        get() = ratingType == Rating.UNKNOWN

    val tagList: List<String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        tags.split(TAG_SPLIT)
            .map { it.trim().removeSuffix(",").removePrefix(",").trim() }
            .filter { it.isNotBlank() }
    }

    val isVideo: Boolean
        get() {
            val clean = url.substringBefore("?").substringBefore("#").lowercase()
            return clean.endsWith(".mp4") || clean.endsWith(".webm") || clean.endsWith(".mkv") || clean.endsWith(".mov")
        }

    val isGif: Boolean
        get() {
            if (isVideo) return false
            val clean = url.substringBefore("?").substringBefore("#").lowercase()
            val cleanPreview = preview.substringBefore("?").substringBefore("#").lowercase()
            val cleanSample = sample.substringBefore("?").substringBefore("#").lowercase()
            if (clean.endsWith(".gif") || cleanPreview.endsWith(".gif") || cleanSample.endsWith(".gif")) return true
            val hasStaticExt = clean.endsWith(".jpg") || clean.endsWith(".jpeg") || clean.endsWith(".png") || clean.endsWith(".webp") || clean.endsWith(".avif")
            return !hasStaticExt && tagList.any { it.equals("gif", ignoreCase = true) || it.equals("animated_gif", ignoreCase = true) }
        }

    val postWebUrl: String
        get() = when (sourceId.ifBlank { source }.lowercase().removeSuffix(".re").removeSuffix(".net")) {
            "realbooru" -> if (id.isNotBlank()) "https://realbooru.com/index.php?page=post&s=view&id=$id" else url
            "rule34" -> if (id.isNotBlank()) "https://rule34.xxx/index.php?page=post&s=view&id=$id" else url
            "gelbooru" -> if (id.isNotBlank()) "https://gelbooru.com/index.php?page=post&s=view&id=$id" else url
            "safebooru" -> if (id.isNotBlank()) "https://safebooru.org/index.php?page=post&s=view&id=$id" else url
            "tbib" -> if (id.isNotBlank()) "https://tbib.org/index.php?page=post&s=view&id=$id" else url
            "yande" -> if (id.isNotBlank()) "https://yande.re/post/show/$id" else url
            "konachan" -> if (id.isNotBlank()) "https://konachan.com/post/show/$id" else url
            "sankaku" -> if (id.isNotBlank()) "https://chan.sankakucomplex.com/posts/$id" else url
            else -> url
        }

    fun gridImageUrl(preferLarge: Boolean): String {
        val candidates = if (preferLarge) listOf(sample, preview, url) else listOf(preview, sample, url)
        return candidates.firstOrNull { it.isNotBlank() && !isVideoFileUrl(it) }
            ?: preview.ifBlank { sample.ifBlank { url } }
    }
}

private val MD5_PATTERN = Regex("(?<![0-9a-fA-F])[0-9a-fA-F]{32}(?![0-9a-fA-F])")
private val TAG_SPLIT = Regex("[\\s,]+")

private fun isVideoFileUrl(value: String): Boolean {
    val clean = value.substringBefore("?").substringBefore("#").lowercase()
    return clean.endsWith(".mp4") || clean.endsWith(".webm") || clean.endsWith(".mkv") || clean.endsWith(".mov")
}
