package com.booru.app.core.recommendations

import com.booru.app.core.model.RemoteMedia
import com.booru.app.core.tags.TagCategory
import com.booru.app.core.tags.TagClassifier

object RecommendationEngine {
    private const val FAVORITE_RECENCY_HALF_RANK = 40.0
    private const val FAVORITE_RECENCY_FLOOR = 0.35f
    private const val REC_FAVORITE_SHARE = 0.65f
    private val TAG_SPLIT_REGEX = Regex("[\\s,]+")

    fun computeRecommendationScores(
        favorites: List<RemoteMedia>,
        blacklist: List<String>,
        recorded: Map<String, Float>
    ): List<Pair<String, Float>> {
        val blocked = blacklist.mapTo(HashSet()) { it.lowercase() }
        val favoriteWeights = HashMap<String, Float>()
        val docFreq = HashMap<String, Int>()
        for ((rank, fav) in favorites.withIndex()) {
            val recency = Math.pow(0.5, rank.toDouble() / FAVORITE_RECENCY_HALF_RANK)
                .toFloat()
                .coerceAtLeast(FAVORITE_RECENCY_FLOOR)
            val tags = if (fav.tagList.isNotEmpty()) fav.tagList else fav.tags.split(TAG_SPLIT_REGEX)
            val seenInFav = HashSet<String>()
            for (rawTag in tags) {
                val tag = TagClassifier.normalizeTag(rawTag)
                if (!TagClassifier.isRecommendationCandidate(tag)) continue
                if (tag in blocked) continue
                if (!seenInFav.add(tag)) continue
                val multiplier = when (TagClassifier.classify(tag).category) {
                    TagCategory.CHARACTER -> 5.0f
                    TagCategory.COPYRIGHT -> 4.0f
                    TagCategory.ARTIST -> 3.5f
                    TagCategory.GENERAL -> 0.8f
                    else -> 0.15f
                }
                favoriteWeights[tag] = (favoriteWeights[tag] ?: 0f) + multiplier * recency
                docFreq[tag] = (docFreq[tag] ?: 0) + 1
            }
        }
        for ((tag, df) in docFreq) {
            val current = favoriteWeights[tag] ?: continue
            val repeatBoost = 1f + kotlin.math.ln(1f + df.toFloat())
            val idfFactor = if (favorites.size >= 8 && df.toFloat() / favorites.size > 0.45f) 0.35f else 1f
            favoriteWeights[tag] = current * repeatBoost * idfFactor
        }
        val behaviorWeights = HashMap<String, Float>()
        for ((tag, rawWeight) in recorded) {
            val clean = TagClassifier.normalizeTag(tag)
            if (!TagClassifier.isRecommendationCandidate(clean)) continue
            if (clean in blocked) continue
            val multiplier = when (TagClassifier.classify(clean).category) {
                TagCategory.CHARACTER -> 3.0f
                TagCategory.COPYRIGHT -> 2.5f
                TagCategory.ARTIST -> 2.5f
                TagCategory.GENERAL -> 0.7f
                else -> 0.15f
            }
            val signed = if (rawWeight >= 0f) {
                kotlin.math.ln(1f + rawWeight) * multiplier
            } else {
                -kotlin.math.ln(1f - rawWeight) * multiplier
            }
            behaviorWeights[clean] = (behaviorWeights[clean] ?: 0f) + signed
        }
        val favoriteMax = favoriteWeights.values.maxOrNull()?.takeIf { it > 0f }
        val behaviorMax = behaviorWeights.values.maxOfOrNull { kotlin.math.abs(it) }?.takeIf { it > 0f }
        val favoriteShare = when {
            favoriteMax == null -> 0f
            behaviorMax == null -> 1f
            else -> REC_FAVORITE_SHARE
        }
        val combined = HashMap<String, Float>()
        if (favoriteMax != null) {
            for ((tag, w) in favoriteWeights) combined[tag] = w / favoriteMax * favoriteShare
        }
        if (behaviorMax != null) {
            for ((tag, w) in behaviorWeights) combined[tag] = (combined[tag] ?: 0f) + w / behaviorMax * (1f - favoriteShare)
        }
        return combined.entries
            .filter { it.value > 0f }
            .sortedByDescending { it.value }
            .take(60)
            .map { it.key to it.value }
    }

    fun blendRecommendationFeed(
        generalPosts: List<RemoteMedia>,
        tagPosts: List<List<RemoteMedia>>,
        ratio: Float,
        existingKeys: Set<String> = emptySet(),
        maxPerTag: Int = Int.MAX_VALUE
    ): List<RemoteMedia> {
        val nonNullGeneral = generalPosts.filterNot { it.mediaKey in existingKeys || it.contentKey in existingKeys }
        val nonNullTagPosts = tagPosts.map { list ->
            list.filterNot { it.mediaKey in existingKeys || it.contentKey in existingKeys }.take(maxPerTag)
        }

        if (nonNullGeneral.isEmpty() && nonNullTagPosts.all { it.isEmpty() }) return emptyList()
        if (nonNullTagPosts.all { it.isEmpty() }) return nonNullGeneral

        val seen = existingKeys.toMutableSet()
        val recQueue = ArrayDeque<RemoteMedia>()
        val tagQueues = nonNullTagPosts.map { ArrayDeque(it) }

        while (tagQueues.any { it.isNotEmpty() }) {
            for (q in tagQueues) {
                if (q.isNotEmpty()) {
                    val item = q.removeFirst()
                    if (item.mediaKey !in seen && item.contentKey !in seen) {
                        seen.add(item.mediaKey)
                        seen.add(item.contentKey)
                        recQueue.add(item)
                    }
                }
            }
        }

        if (nonNullGeneral.isEmpty()) {
            return recQueue.toList()
        }

        val genQueue = ArrayDeque<RemoteMedia>()
        for (item in nonNullGeneral) {
            if (item.mediaKey !in seen && item.contentKey !in seen) {
                seen.add(item.mediaKey)
                seen.add(item.contentKey)
                genQueue.add(item)
            }
        }

        val result = mutableListOf<RemoteMedia>()
        var recAcc = 0f
        val clampedRatio = ratio.coerceIn(0.1f, 0.9f)
        if (recQueue.size >= 6) {
            val maxGeneral = kotlin.math.ceil(recQueue.size * (1f - clampedRatio) / clampedRatio).toInt()
            while (genQueue.size > maxGeneral) genQueue.removeLast()
        }

        while (genQueue.isNotEmpty() || recQueue.isNotEmpty()) {
            recAcc += clampedRatio
            val pickRec = if (recAcc >= 1f && recQueue.isNotEmpty()) {
                recAcc -= 1f
                true
            } else if (genQueue.isEmpty()) {
                true
            } else {
                false
            }

            val item = if (pickRec && recQueue.isNotEmpty()) {
                recQueue.removeFirst()
            } else if (genQueue.isNotEmpty()) {
                genQueue.removeFirst()
            } else if (recQueue.isNotEmpty()) {
                recQueue.removeFirst()
            } else null

            if (item != null) {
                result.add(item)
            }
        }

        return result
    }
}
