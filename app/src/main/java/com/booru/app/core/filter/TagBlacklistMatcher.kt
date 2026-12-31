package com.booru.app.core.filter

import com.booru.app.core.model.RemoteMedia

object TagBlacklistMatcher {

    fun matchesTag(pattern: String, tag: String): Boolean {
        if (pattern.isBlank() || tag.isBlank()) return false
        val p = pattern.trim().lowercase()
        val t = tag.trim().lowercase()

        if (!p.contains('*')) {
            return p == t
        }

        val inner = p.trim('*')
        if (inner.isEmpty()) return false

        if (!inner.contains('*')) {
            return when {
                p.startsWith('*') && p.endsWith('*') -> t.contains(inner)
                p.startsWith('*') -> t.endsWith(inner)
                else -> t.startsWith(inner)
            }
        }

        var pi = 0
        var ti = 0
        var starIdx = -1
        var matchIdx = 0
        while (ti < t.length) {
            if (pi < p.length && p[pi] == t[ti]) {
                pi++
                ti++
            } else if (pi < p.length && p[pi] == '*') {
                starIdx = pi
                matchIdx = ti
                pi++
            } else if (starIdx != -1) {
                pi = starIdx + 1
                matchIdx++
                ti = matchIdx
            } else {
                return false
            }
        }
        while (pi < p.length && p[pi] == '*') pi++
        return pi == p.length
    }

    fun isBlacklisted(media: RemoteMedia, blacklist: Collection<String>): Boolean {
        if (blacklist.isEmpty()) return false
        val mediaTags = media.tagList.map { it.lowercase() }.toSet()
        if (mediaTags.isEmpty()) return false
        val mediaTagsStripped = mediaTags.mapNotNull { if (it.contains(":")) it.substringAfter(":") else null }.toSet()

        return blacklist.any { bl ->
            val clean = bl.trim().lowercase()
            if (clean.isBlank()) return@any false

            val hasWildcard = clean.contains("*")
            val hasColon = clean.contains(":")

            if (!hasWildcard) {
                if (hasColon) {
                    clean in mediaTags
                } else {
                    clean in mediaTags || clean in mediaTagsStripped
                }
            } else {
                if (hasColon) {
                    mediaTags.any { tag -> matchesTag(clean, tag) }
                } else {
                    mediaTags.any { tag -> matchesTag(clean, tag) } ||
                        mediaTagsStripped.any { tag -> matchesTag(clean, tag) }
                }
            }
        }
    }
}
