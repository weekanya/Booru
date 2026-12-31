package com.booru.app.core.filter

object FurryFilter {

    val EXCLUDE_QUERY_TAGS = listOf("-furry")

    private val FURRY_TAGS = setOf(
        "furry",
        "furry_female",
        "furry_male",
        "furry_only",
        "furry_with_furry",
        "furry_with_non-furry",
        "anthro",
        "anthrofied",
        "anthro_only",
        "feral",
        "fursona",
        "fursuit",
        "yiff",
        "scalie",
        "protogen",
        "sergal"
    )

    private val TAG_SPLIT = Regex("[\\s,]+")

    fun isFurryPost(tags: String): Boolean {
        if (tags.isBlank()) return false
        return tags.split(TAG_SPLIT).any { isFurryTag(it) }
    }

    fun isFurryTag(rawTag: String): Boolean {
        val clean = rawTag.trim().lowercase()
        if (clean.isBlank()) return false
        val stripped = if (clean.contains(':')) clean.substringAfter(':') else clean
        return stripped in FURRY_TAGS || stripped.startsWith("furry_") || stripped.startsWith("anthro_")
    }
}
