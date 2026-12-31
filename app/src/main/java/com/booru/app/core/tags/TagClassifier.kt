package com.booru.app.core.tags

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.booru.app.core.i18n.AppLanguage
import com.booru.app.core.i18n.Strings

enum class TagCategory(
    val displayName: String,
    val seed: Color,
    val icon: ImageVector
) {
    ARTIST(
        displayName = "Artist",
        seed = Color(0xFFD32F2F),
        icon = Icons.Rounded.Palette
    ),
    CHARACTER(
        displayName = "Character",
        seed = Color(0xFF2E7D32),
        icon = Icons.Rounded.Person
    ),
    COPYRIGHT(
        displayName = "Copyright",
        seed = Color(0xFF7B1FA2),
        icon = Icons.Rounded.AutoStories
    ),
    META(
        displayName = "Meta",
        seed = Color(0xFFE65100),
        icon = Icons.Rounded.Info
    ),
    GENERAL(
        displayName = "General",
        seed = Color(0xFF1976D2),
        icon = Icons.Rounded.Tag
    );

    fun localizedName(lang: AppLanguage): String = when (this) {
        ARTIST -> Strings.tr(lang, "Artist", "Автор", "アーティスト", "画师", "작가", "الفنان")
        CHARACTER -> Strings.tr(lang, "Character", "Персонаж", "キャラクター", "角色", "캐릭터", "الشخصية")
        COPYRIGHT -> Strings.tr(lang, "Copyright", "Франшиза", "作品", "作品", "작품", "العمل")
        META -> Strings.tr(lang, "Meta", "Мета", "メタ", "元数据", "메타", "بيانات وصفية")
        GENERAL -> Strings.tr(lang, "General", "Общие", "一般", "常规", "일반", "عام")
    }
}

data class ClassifiedTag(
    val rawTag: String,
    val displayTag: String,
    val category: TagCategory
)

object TagClassifier {

    private val KNOWN_META_TAGS = setOf(
        "highres", "absurdres", "superabsurdres", "incredibly_absurdres",
        "huge_filesize", "translated", "translation_request", "partially_translated",
        "commentary", "commentary_request", "commentary_typo", "scan", "lossless",
        "ai_generated", "third-party_edit", "bad_id", "tagme", "check_my_tags",
        "source_request", "artist_request", "character_request", "copyright_request",
        "md5_mismatch", "duplicate", "watermark", "sample", "poor_quality"
    )

    private val RES_META_REGEX = Regex("^(low|high|absurd|superabsurd|incredibly_absurd|huge|ultra)res$")
    private val COUNT_PERSON_REGEX = Regex("""^(\d+\+?|multiple|no)[\s_]*(girls?|boys?|females?|males?|others?)$""")

    private val COMMON_GENERAL_DESCRIPTORS = setOf(
        "solo", "duo", "trio", "group", "female", "male", "hetero", "yuri", "yaoi",
        "looking_at_viewer", "simple_background", "white_background", "transparent_background",
        "black_background", "monochrome", "greyscale", "grayscale", "comic", "parody",
        "watermark", "sample", "bad_id", "tagme", "scan", "poor_quality", "md5_mismatch",
        "official_art", "anime", "manga", "game_cg", "animated", "video", "webm", "mp4",
        "sound", "lossless", "ai_generated", "novelai", "stable_diffusion",
        "safe", "general", "questionable", "explicit", "uncensored", "censored"
    )

    fun normalizeTag(raw: String): String {
        var tag = raw.trim()
        if (tag.contains('&')) tag = org.jsoup.parser.Parser.unescapeEntities(tag, false)
        tag = tag.lowercase().trim(',', ';', '"', '\'')
        if (tag.endsWith('.') && tag.indexOf('.') == tag.lastIndex) tag = tag.trimEnd('.')
        if (tag.length > 2 && tag.startsWith("(") && tag.endsWith(")") && tag.count { it == '(' } == 1) tag = tag.substring(1, tag.length - 1)
        while (tag.startsWith("(") && tag.count { it == '(' } > tag.count { it == ')' }) tag = tag.drop(1)
        while (tag.endsWith(")") && tag.count { it == ')' } > tag.count { it == '(' }) tag = tag.dropLast(1)
        if (tag.count { it == '(' } > tag.count { it == ')' } && tag.contains("_(")) tag += ")"
        return tag.trim()
    }

    fun isRecommendationCandidate(tag: String): Boolean {
        val lower = normalizeTag(tag)
        if (lower.length <= 1 || lower.contains(":") || lower.startsWith("-")) return false
        if (COUNT_PERSON_REGEX.matches(lower)) return false
        if (lower in COMMON_GENERAL_DESCRIPTORS) return false
        if (RES_META_REGEX.matches(lower) || lower.contains("resolution") || lower.contains("filesize")) return false
        if (lower.endsWith("_request") || lower.contains("commentary") || lower.contains("translated")) return false
        if (lower in KNOWN_META_TAGS) return false
        return true
    }

    fun classify(tag: String, typeHint: String = ""): ClassifiedTag {
        val raw = tag.trim()
        val lower = raw.lowercase()
        val hint = typeHint.trim().lowercase().ifBlank { TagCategoryCache.hint(lower) }

        val category = when {
            hint == "1" || hint == "artist" || hint == "art" -> TagCategory.ARTIST
            hint == "4" || hint == "character" || hint == "char" -> TagCategory.CHARACTER
            hint == "3" || hint == "copyright" || hint == "series" || hint == "copy" -> TagCategory.COPYRIGHT
            hint == "5" || hint == "meta" || hint == "metadata" -> TagCategory.META
            hint == "0" || hint == "general" || hint == "tag" -> TagCategory.GENERAL
            lower.startsWith("artist:") || lower.startsWith("art:") || lower.endsWith("_(artist)") || lower.endsWith("_(style)") || lower.startsWith("by_") -> TagCategory.ARTIST
            lower.startsWith("character:") || lower.startsWith("char:") -> TagCategory.CHARACTER
            lower.startsWith("copyright:") || lower.startsWith("series:") || lower.startsWith("copy:") || lower.endsWith("_(series)") || lower.endsWith("_(franchise)") || lower.endsWith("_(game)") || lower.endsWith("_(anime)") -> TagCategory.COPYRIGHT
            lower.startsWith("meta:") || lower.startsWith("metadata:") || lower in KNOWN_META_TAGS -> TagCategory.META
            lower.endsWith("_request") || lower.contains("commentary") || lower.contains("translated") -> TagCategory.META
            RES_META_REGEX.matches(lower) || lower.contains("filesize") -> TagCategory.META
            lower.contains("_(") && lower.endsWith(")") -> TagCategory.CHARACTER
            else -> TagCategory.GENERAL
        }

        val display = when {
            lower.startsWith("artist:") -> raw.substring(7)
            lower.startsWith("art:") -> raw.substring(4)
            lower.startsWith("character:") -> raw.substring(10)
            lower.startsWith("char:") -> raw.substring(5)
            lower.startsWith("copyright:") -> raw.substring(10)
            lower.startsWith("series:") -> raw.substring(7)
            lower.startsWith("copy:") -> raw.substring(5)
            lower.startsWith("meta:") -> raw.substring(5)
            lower.startsWith("metadata:") -> raw.substring(9)
            else -> raw
        }.replace("_", " ")

        return ClassifiedTag(rawTag = raw, displayTag = display, category = category)
    }
}
