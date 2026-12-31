package com.booru.app.feature.shell

import com.booru.app.core.booru.BooruRepository
import com.booru.app.core.filter.FurryFilter
import com.booru.app.core.filter.TagBlacklistMatcher
import com.booru.app.core.model.BooruCredentials
import com.booru.app.core.model.BooruException
import com.booru.app.core.model.ContentType
import com.booru.app.core.model.CustomBooruSource
import com.booru.app.core.model.RemoteMedia
import com.booru.app.core.model.SearchPage
import com.booru.app.core.model.SortOrder
import com.booru.app.core.recommendations.RecommendationEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

internal data class FeedParams(
    val source: String,
    val tags: String,
    val safeMode: Boolean,
    val excludeSafe: Boolean,
    val noAi: Boolean,
    val noFurry: Boolean,
    val sortOrder: SortOrder,
    val minScore: Int,
    val contentTypes: Set<ContentType>,
    val blacklist: List<String>,
    val credentials: BooruCredentials,
    val customSources: List<CustomBooruSource>,
    val disabledSourceKeys: Set<String>,
    val allowFurry: Boolean,
    val recRatio: Float,
    val recExclude: Set<String> = emptySet()
) {
    val popular: Boolean
        get() = sortOrder == SortOrder.SCORE && tags.isBlank() && minScore == 0

    fun accepts(item: RemoteMedia): Boolean {
        if (TagBlacklistMatcher.isBlacklisted(item, blacklist)) return false
        if (noFurry && !allowFurry && FurryFilter.isFurryPost(item.tags)) return false
        if (minScore > 0 && !item.sourceId.equals("realbooru", ignoreCase = true) && !item.source.equals("realbooru", ignoreCase = true) && item.score < minScore) return false
        if (contentTypes.isEmpty()) return true
        return (contentTypes.contains(ContentType.PHOTOS) && !item.isVideo && !item.isGif) ||
            (contentTypes.contains(ContentType.VIDEOS) && item.isVideo) ||
            (contentTypes.contains(ContentType.GIFS) && item.isGif)
    }
}

internal data class FeedBatch(
    val items: List<RemoteMedia>,
    val lastPage: Int,
    val hasMore: Boolean
)

internal class FeedLoader(private val repo: BooruRepository) {
    companion object {
        private const val REC_MAX_PER_TAG = 6
        private const val REC_TAG_PAGE_LIMIT = 15
        private const val FILTERED_TARGET_COUNT = 24
        private val REC_TAG_EXCLUDED_SOURCES = setOf("realbooru")
    }

    suspend fun page(
        params: FeedParams,
        tags: String,
        page: Int,
        sort: SortOrder = params.sortOrder,
        limit: Int = BooruRepository.PAGE_SIZE,
        excludeSources: Set<String> = emptySet()
    ): SearchPage = repo.searchPage(
        source = params.source,
        tags = tags,
        safeMode = params.safeMode,
        excludeSafe = params.excludeSafe,
        noAi = params.noAi,
        page = page,
        sortOrder = if (params.popular && sort != SortOrder.RANDOM) SortOrder.NEWEST else sort,
        contentTypes = params.contentTypes,
        credentials = params.credentials,
        customSources = params.customSources,
        limit = limit,
        excludeSources = excludeSources + params.disabledSourceKeys,
        popular = params.popular,
        excludeTags = params.blacklist,
        minScore = params.minScore
    )

    private suspend fun recommendationPage(
        params: FeedParams,
        page: Int,
        recTags: List<String>,
        tagPages: Map<String, Int>,
        existingKeys: Set<String>
    ): Pair<List<RemoteMedia>, Boolean> = coroutineScope {
        val general = async {
            try {
                Result.success(page(params, tags = "", page = page, sort = params.sortOrder))
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
        val tagged = recTags.map { recTag ->
            async {
                try {
                    Result.success(page(params, tags = recTag, page = tagPages[recTag] ?: 0, limit = REC_TAG_PAGE_LIMIT, excludeSources = REC_TAG_EXCLUDED_SOURCES))
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
        }
        val generalResult = general.await()
        val taggedResults = tagged.awaitAll()
        if (generalResult.isFailure && taggedResults.none { it.isSuccess }) {
            throw generalResult.exceptionOrNull() ?: BooruException("Failed to load data")
        }
        val genList = generalResult.getOrNull()?.items.orEmpty().filter { params.accepts(it) }
        val tagLists = taggedResults.map { r ->
            r.getOrNull()?.items.orEmpty().filter { params.accepts(it) && it.mediaKey !in params.recExclude && it.contentKey !in params.recExclude }
        }
        val blended = withContext(Dispatchers.Default) {
            RecommendationEngine.blendRecommendationFeed(
                genList,
                tagLists,
                params.recRatio,
                existingKeys,
                maxPerTag = (REC_MAX_PER_TAG * (0.5f + params.recRatio)).toInt().coerceIn(3, REC_TAG_PAGE_LIMIT)
            )
        }
        val hasMore = (generalResult.getOrNull()?.rawCount ?: 0) > 0 || taggedResults.any { (it.getOrNull()?.rawCount ?: 0) > 0 }
        blended to hasMore
    }

    suspend fun fetchFeed(
        params: FeedParams,
        startPage: Int,
        existingKeys: Set<String>,
        recTags: List<String>?,
        tagPages: Map<String, Int> = emptyMap()
    ): FeedBatch {
        val (firstItems, firstHasMore) = if (recTags != null) {
            recommendationPage(params, startPage, recTags, tagPages, existingKeys)
        } else {
            val result = page(params, tags = params.tags, page = startPage)
            result.items to (result.rawCount > 0)
        }

        val seen = existingKeys.toHashSet()
        val collected = mutableListOf<RemoteMedia>()
        suspend fun absorb(items: List<RemoteMedia>): Int {
            val accepted = withContext(Dispatchers.Default) { items.filter { params.accepts(it) } }
            var added = 0
            for (item in accepted) {
                if (item.mediaKey in seen || item.contentKey in seen) continue
                seen.add(item.mediaKey)
                seen.add(item.contentKey)
                collected.add(item)
                added++
            }
            return added
        }
        absorb(firstItems)

        var lastPage = startPage
        var hasMore = firstHasMore
        val target = if (params.contentTypes.isNotEmpty() || params.minScore > 0) FILTERED_TARGET_COUNT else 1
        val maxExtraPages = if (params.contentTypes.isNotEmpty() || params.minScore > 0) 8 else 3
        var extraPages = 0
        var dryPages = 0
        val extraSort = params.sortOrder
        while (hasMore && collected.size < target && extraPages < maxExtraPages && dryPages < 3) {
            lastPage++
            extraPages++
            val next = page(params, tags = params.tags, page = lastPage, sort = extraSort)
            hasMore = next.rawCount > 0
            if (absorb(next.items) == 0) dryPages++ else dryPages = 0
        }
        return FeedBatch(collected, lastPage, hasMore)
    }
}
