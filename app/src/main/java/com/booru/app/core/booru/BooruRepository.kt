package com.booru.app.core.booru

import android.util.Log
import com.booru.app.core.filter.AiFilter
import com.booru.app.core.filter.FurryFilter
import com.booru.app.core.model.BooruAuthException
import com.booru.app.core.model.BooruBlockedException
import com.booru.app.core.model.BooruCredentials
import com.booru.app.core.model.BooruEngine
import com.booru.app.core.model.BooruException
import com.booru.app.core.model.BooruHttpException
import com.booru.app.core.model.BooruNetworkException
import com.booru.app.core.model.BooruTimeoutException
import com.booru.app.core.model.ContentType
import com.booru.app.core.model.CustomBooruSource
import com.booru.app.core.model.Rating
import com.booru.app.core.model.RemoteMedia
import com.booru.app.core.model.SearchPage
import com.booru.app.core.model.SortOrder
import com.booru.app.core.model.TagSuggestion
import com.booru.app.core.network.NetworkClient
import com.booru.app.core.network.await
import com.booru.app.core.tags.TagCategoryCache
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

private class BooruRedirectException(message: String) : IOException(message)


class BooruRepository(
    private val client: OkHttpClient = NetworkClient.baseClient.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .callTimeout(9, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(false)
        .addNetworkInterceptor { chain ->
            val request = chain.request()
            val response = chain.proceed(request)
            if (response.isRedirect) {
                val location = response.header("Location")
                if (!location.isNullOrBlank()) {
                    val targetUrl = request.url.resolve(location)
                    if (targetUrl != null) {
                        if (request.url.isHttps && !targetUrl.isHttps) {
                            response.close()
                            throw BooruRedirectException("Insecure redirect to non-HTTPS URL blocked")
                        }
                        val hasCredentials = request.url.queryParameter("api_key") != null ||
                                request.url.queryParameter("user_id") != null ||
                                request.url.queryParameter("login") != null ||
                                request.header("Authorization") != null
                        if (hasCredentials && (!targetUrl.host.equals(request.url.host, ignoreCase = true) || targetUrl.port != request.url.port)) {
                            response.close()
                            throw BooruRedirectException("Cross-host redirect blocked for authenticated request")
                        }
                    }
                }
            }
            response
        }
        .build()
) {
    @Volatile private var realbooruPageSize = 0
    @Volatile var excludeFurry = false
    private val blockedUntil = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val sankakuCursors = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val realbooruScores = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val autocomplete = BooruAutocomplete(client, ::readBoundedBody, Companion::sanitizeErrorMessage)

    private fun isBlocked(key: String): Boolean {
        val until = blockedUntil[key] ?: return false
        if (System.currentTimeMillis() < until) return true
        blockedUntil.remove(key, until)
        return false
    }

    private fun checkBlocked(key: String, displayName: String, code: Int, body: String) {
        if (code != 403 && code != 503) return
        val isCloudflare = body.contains("cloudflare", ignoreCase = true)
        val isBlockPage = body.contains("you have been blocked", ignoreCase = true) ||
            body.contains("Attention Required", ignoreCase = true) ||
            body.contains("Just a moment", ignoreCase = true) ||
            body.contains("cf-chl", ignoreCase = true)
        if (isCloudflare && isBlockPage) {
            blockedUntil[key] = System.currentTimeMillis() + BLOCK_COOLDOWN_MS
            throw BooruBlockedException(key, "$displayName blocked the request")
        }
    }

    companion object {
        const val TAG = "BooruRepo"
        const val PAGE_SIZE = 40
        const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36 BooruClient/1.0"
        private const val MAX_RETRY_AFTER_SECONDS = 2
        private const val SINGLE_SOURCE_TIMEOUT_MS = 9000L
        private const val MULTI_SOURCE_TIMEOUT_MS = 4500L
        private const val BLOCK_COOLDOWN_MS = 15 * 60 * 1000L
        private const val MAX_API_RESPONSE_BYTES = 16L * 1024L * 1024L
        internal const val SANKAKU_USER_AGENT = "SCClient/1.0"
        private const val MAX_SANKAKU_CURSORS = 200
        private const val MAX_REALBOORU_SCORES = 500
        private val TAG_SPLIT_REGEX = Regex("[\\s,]+")
        private val SENSITIVE_URL_KEYS = setOf("api_key", "user_id", "password", "login", "token", "secret", "auth", "pass", "api-key", "apikey")
        internal val SANITIZE_ERROR_REGEX = Regex("(?i)(api[-_]?key|user[-_]?id|password|login|token|secret|auth|pass)=[^&\\s]+")


        const val SOURCE_ALL = "All sources"
        const val SOURCE_SAFEBOORU = "Safebooru"
        const val SOURCE_YANDE = "Yande.re"
        const val SOURCE_RULE34 = "Rule34"
        const val SOURCE_GELBOORU = "Gelbooru"
        const val SOURCE_SANKAKU = "Sankaku"
        const val SOURCE_REALBOORU = "Realbooru"
        const val SOURCE_TBIB = "TBIB"
        const val SOURCE_KONACHAN = "Konachan"

        val AVAILABLE_SOURCES = listOf(
            SOURCE_ALL,
            SOURCE_RULE34,
            SOURCE_GELBOORU,
            SOURCE_SANKAKU,
            SOURCE_REALBOORU,
            SOURCE_TBIB,
            SOURCE_YANDE,
            SOURCE_KONACHAN,
            SOURCE_SAFEBOORU
        )

        internal fun sanitizeErrorMessage(msg: String?): String {
            if (msg == null) return "Unknown error"
            return msg.replace(SANITIZE_ERROR_REGEX, "$1=[REDACTED]")
        }

        fun isAiGeneratedPost(tags: String): Boolean {
            return com.booru.app.core.filter.AiFilter.isAiGeneratedPost(tags)
        }

        fun getSourceDisplayName(key: String, customSources: List<CustomBooruSource> = emptyList()): String {
            val custom = customSources.find { it.id == key || it.key == key }
            if (custom != null) return custom.name
            if (key == SOURCE_ALL || key.equals("all sources", ignoreCase = true)) return "Recommendations"
            return when (key.lowercase()) {
                "rule34"    -> SOURCE_RULE34
                "gelbooru"  -> SOURCE_GELBOORU
                "sankaku"   -> SOURCE_SANKAKU
                "realbooru" -> SOURCE_REALBOORU
                "tbib"      -> SOURCE_TBIB
                "yande"     -> SOURCE_YANDE
                "konachan"  -> SOURCE_KONACHAN
                "safebooru" -> SOURCE_SAFEBOORU
                else        -> key
            }
        }
    }

    suspend fun searchPage(
        source: String,
        tags: String,
        safeMode: Boolean,
        excludeSafe: Boolean = false,
        noAi: Boolean = false,
        page: Int = 0,
        sortOrder: SortOrder = SortOrder.NEWEST,
        contentTypes: Set<ContentType> = emptySet(),
        credentials: BooruCredentials = BooruCredentials(),
        customSources: List<CustomBooruSource> = emptyList(),
        limit: Int = PAGE_SIZE,
        excludeSources: Set<String> = emptySet(),
        popular: Boolean = false,
        excludeTags: List<String> = emptyList(),
        minScore: Int = 0
    ): SearchPage = withContext(Dispatchers.IO) {
        val ratingless = source == SOURCE_REALBOORU
        val effectiveSafe = safeMode && !ratingless
        val effectiveExcludeSafe = excludeSafe && !ratingless
        val customMatch = customSources.find { it.id == source || it.key == source }
        val wantsOnlyVideos = contentTypes.contains(ContentType.VIDEOS) && !contentTypes.contains(ContentType.PHOTOS) && !contentTypes.contains(ContentType.GIFS)
        val allTargets = when {
            customMatch != null -> if (!customMatch.enabled) emptyList() else listOf(customMatch.id)
            source == SOURCE_SAFEBOORU -> if (effectiveExcludeSafe || wantsOnlyVideos) emptyList() else listOf("safebooru")
            source == SOURCE_YANDE     -> if (wantsOnlyVideos) emptyList() else listOf("yande")
            source == SOURCE_RULE34    -> listOf("rule34")
            source == SOURCE_GELBOORU  -> listOf("gelbooru")
            source == SOURCE_SANKAKU   -> listOf("sankaku")
            source == SOURCE_REALBOORU -> listOf("realbooru")
            source == SOURCE_TBIB      -> if (wantsOnlyVideos) emptyList() else listOf("tbib")
            source == SOURCE_KONACHAN  -> if (wantsOnlyVideos) emptyList() else listOf("konachan")
            else -> {
                val all = if (wantsOnlyVideos) {
                    listOf("rule34", "gelbooru", "sankaku", "realbooru")
                } else if (effectiveExcludeSafe) {
                    listOf("rule34", "gelbooru", "sankaku", "realbooru", "tbib", "yande", "konachan")
                } else {
                    listOf("rule34", "gelbooru", "sankaku", "realbooru", "tbib", "yande", "konachan", "safebooru")
                }
                if (effectiveSafe) all - "realbooru" else all
            }
        }
        val keyless = buildSet {
            if (allTargets.size > 1) {
                if (credentials.rule34ApiKey.isBlank() || credentials.rule34UserId.isBlank()) add("rule34")
                if (credentials.gelbooruApiKey.isBlank() || credentials.gelbooruUserId.isBlank()) add("gelbooru")
            }
        }
        val blocked = if (allTargets.size > 1) allTargets.filterTo(HashSet()) { isBlocked(it) } else emptySet()
        val targets = allTargets.filterNot { it in excludeSources || it in keyless || it in blocked }
            .ifEmpty { allTargets.filterNot { it in excludeSources || it in blocked } }

        if (targets.isEmpty()) {
            blocked.firstOrNull()?.let { throw BooruBlockedException(it, "${getSourceDisplayName(it, customSources)} blocked the request") }
            return@withContext SearchPage(emptyList(), 0)
        }

        val timeoutMs = if (targets.size == 1) SINGLE_SOURCE_TIMEOUT_MS else MULTI_SOURCE_TIMEOUT_MS
        val pageLimit = limit.coerceIn(1, PAGE_SIZE)
        val outcomes = coroutineScope {
            targets.map { key ->
                async {
                    try {
                        val list = withTimeoutOrNull(timeoutMs) {
                            requestSourceWithRetry(key, tags.trim(), effectiveSafe, effectiveExcludeSafe, noAi, page, sortOrder, contentTypes, credentials, customSources, pageLimit, popular, excludeTags, minScore)
                        } ?: throw BooruTimeoutException(key, "${getSourceDisplayName(key, customSources)} timed out")
                        key to Result.success(list)
                    } catch (c: kotlinx.coroutines.CancellationException) {
                        throw c
                    } catch (e: Exception) {
                        Log.e(TAG, "[$key] Error: ${sanitizeErrorMessage(e.message)}")
                        key to Result.failure(e)
                    }
                }
            }.awaitAll()
        }

        val allResults = mutableListOf<RemoteMedia>()
        val failures = mutableListOf<Pair<String, Throwable>>()
        for ((key, res) in outcomes) {
            res.onSuccess { allResults.addAll(it) }
            res.onFailure { failures.add(key to it) }
        }

        if (allResults.isEmpty() && failures.isNotEmpty() && failures.size == targets.size) {
            val errors = failures.map { it.second }
            val auth = errors.filterIsInstance<BooruAuthException>().firstOrNull()
            val blockedError = errors.filterIsInstance<BooruBlockedException>().firstOrNull()
            val network = errors.firstOrNull { it is IOException && it !is SocketTimeoutException }
            val isTimeout = { e: Throwable -> e is BooruTimeoutException || e is SocketTimeoutException }
            val isTransport = { e: Throwable -> e is IOException || isTimeout(e) || e is BooruAuthException || e is BooruBlockedException }
            when {
                targets.size == 1 -> throw errors.first()
                network != null && errors.all(isTransport) -> throw BooruNetworkException(network)
                errors.all(isTimeout) -> throw BooruTimeoutException(source, "${getSourceDisplayName(source, customSources)} timed out")
                blockedError != null && errors.all { it is BooruBlockedException } -> throw blockedError
                auth != null && errors.all { it is BooruAuthException } -> throw auth
                auth != null -> throw auth
                blockedError != null -> throw blockedError
                else -> throw BooruException(errors.joinToString("\n") { sanitizeErrorMessage(it.message ?: "Load failed") })
            }
        }

        val filteredResults = filterMediaList(allResults, effectiveSafe, effectiveExcludeSafe, noAi, minScore)

        if (targets.size > 1 && filteredResults.isNotEmpty()) {
            if (sortOrder == SortOrder.RANDOM) {
                filteredResults.shuffle()
            } else {
                val comparator = if (sortOrder == SortOrder.SCORE) {
                    compareByDescending<RemoteMedia> { it.score }
                } else {
                    compareByDescending<RemoteMedia> { it.createdAt > 0 }
                        .thenByDescending { it.createdAt }
                        .thenByDescending { it.score }
                }
                val queues = filteredResults
                    .groupBy { it.source }
                    .values
                    .map { ArrayDeque(it.sortedWith(comparator)) }
                val merged = ArrayList<RemoteMedia>(filteredResults.size)
                while (queues.any { it.isNotEmpty() }) {
                    for (queue in queues) queue.removeFirstOrNull()?.let { merged.add(it) }
                }
                filteredResults.clear()
                filteredResults.addAll(merged)
            }
        }
        SearchPage(
            items = filteredResults.distinctBy { it.mediaKey }.distinctBy { it.contentKey },
            rawCount = allResults.size,
            failedSources = failures.map { it.first }
        )
    }

    private fun filterMediaList(
        items: List<RemoteMedia>,
        safeMode: Boolean,
        excludeSafe: Boolean,
        noAi: Boolean,
        minScore: Int = 0
    ): MutableList<RemoteMedia> {
        val result = mutableListOf<RemoteMedia>()
        for (item in items) {
            if (safeMode && item.ratingType != Rating.SAFE) {
                continue
            }
            if (excludeSafe && item.ratingType == Rating.SAFE) {
                continue
            }
            if (noAi && isAiGeneratedPost(item.tags)) {
                continue
            }
            if (excludeFurry && com.booru.app.core.filter.FurryFilter.isFurryPost(item.tags)) {
                continue
            }
            if (minScore > 0 && !item.sourceId.equals("realbooru", ignoreCase = true) && !item.source.equals("realbooru", ignoreCase = true) && item.score < minScore) {
                continue
            }
            result.add(item)
        }
        return result
    }

    suspend fun getTagSuggestions(
        source: String,
        query: String,
        customSources: List<CustomBooruSource> = emptyList()
    ): List<TagSuggestion> = autocomplete.getTagSuggestions(source, query, customSources)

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
        minScore: Int = 0
    ): String = BooruQueryBuilder.buildTagQuery(
        userTags = userTags,
        safe = safe,
        excludeSafe = excludeSafe,
        noAi = noAi,
        key = key,
        sortOrder = sortOrder,
        customSources = customSources,
        contentTypes = contentTypes,
        popular = popular,
        excludeTags = excludeTags,
        minScore = minScore,
        excludeFurry = excludeFurry
    )

    private suspend fun requestSourceWithRetry(
        key: String,
        userTags: String,
        safe: Boolean,
        excludeSafe: Boolean,
        noAi: Boolean,
        page: Int,
        sortOrder: SortOrder,
        contentTypes: Set<ContentType> = emptySet(),
        credentials: BooruCredentials,
        customSources: List<CustomBooruSource> = emptyList(),
        limit: Int = PAGE_SIZE,
        popular: Boolean = false,
        excludeTags: List<String> = emptyList(),
        minScore: Int = 0
    ): List<RemoteMedia> {
        val maxAttempts = 2
        var lastException: Exception? = null

        for (attempt in 0 until maxAttempts) {
            val retryDelay: Long
            try {
                return requestSource(key, userTags, safe, excludeSafe, noAi, page, sortOrder, contentTypes, credentials, customSources, limit, popular, excludeTags, minScore)
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (auth: BooruAuthException) {
                throw auth
            } catch (http: BooruHttpException) {
                if (http.statusCode in 400..499 && http.statusCode != 408 && http.statusCode != 429) {
                    throw http
                }
                lastException = http
                retryDelay = if (http.statusCode == 429 && http.retryAfterSec != null) {
                    http.retryAfterSec.coerceIn(1, MAX_RETRY_AFTER_SECONDS) * 1000L
                } else {
                    backoffDelay(attempt)
                }
            } catch (e: BooruRedirectException) {
                throw BooruException(e.message ?: "Redirect blocked", e)
            } catch (e: SocketTimeoutException) {
                throw e
            } catch (e: java.net.UnknownHostException) {
                throw e
            } catch (e: IOException) {
                lastException = e
                retryDelay = backoffDelay(attempt)
            }
            if (attempt < maxAttempts - 1) delay(retryDelay)
        }
        throw lastException ?: BooruException("Failed to fetch from $key")
    }

    private fun backoffDelay(attempt: Int): Long =
        (400L * (1L shl attempt) + Random.nextLong(0, 100)).coerceAtMost(1500L)

    private suspend fun requestSource(
        key: String,
        userTags: String,
        safe: Boolean,
        excludeSafe: Boolean,
        noAi: Boolean,
        page: Int,
        sortOrder: SortOrder,
        contentTypes: Set<ContentType> = emptySet(),
        credentials: BooruCredentials,
        customSources: List<CustomBooruSource> = emptyList(),
        limit: Int = PAGE_SIZE,
        popular: Boolean = false,
        excludeTags: List<String> = emptyList(),
        minScore: Int = 0
    ): List<RemoteMedia> {
        val tagQuery = buildTagQuery(userTags, safe, excludeSafe, noAi, key, sortOrder, customSources, contentTypes, popular, excludeTags, minScore)

        val custom = customSources.find { it.id == key || it.key == key }
        if (custom != null) {
            val base = custom.cleanBaseUrl
            if (!custom.isHttps) {
                throw BooruException("Insecure HTTP connections are not allowed for custom source '${custom.name}'. Please update its URL to HTTPS in Settings.")
            }
            val customKey = credentials.customCredentials[custom.id]?.first
                ?: credentials.customCredentials[custom.key]?.first ?: ""
            val customUid = credentials.customCredentials[custom.id]?.second
                ?: credentials.customCredentials[custom.key]?.second ?: ""
            val fullUrl = when (custom.engine) {
                BooruEngine.GELBOORU -> {
                    "$base/index.php".toHttpUrl().newBuilder().apply {
                        addQueryParameter("page", "dapi")
                        addQueryParameter("s", "post")
                        addQueryParameter("q", "index")
                        addQueryParameter("json", "1")
                        if (tagQuery.isNotBlank()) addQueryParameter("tags", tagQuery)
                        addQueryParameter("limit", limit.toString())
                        addQueryParameter("pid", page.toString())
                        if (customKey.isNotBlank() && customUid.isNotBlank()) {
                            addQueryParameter("api_key", customKey.trim())
                            addQueryParameter("user_id", customUid.trim())
                        }
                    }.build()
                }
                BooruEngine.MOEBOORU -> {
                    "$base/post.json".toHttpUrl().newBuilder().apply {
                        if (tagQuery.isNotBlank()) addQueryParameter("tags", tagQuery)
                        addQueryParameter("limit", limit.toString())
                        addQueryParameter("page", (page + 1).toString())
                    }.build()
                }
                BooruEngine.DANBOORU -> {
                    "$base/posts.json".toHttpUrl().newBuilder().apply {
                        if (tagQuery.isNotBlank()) addQueryParameter("tags", tagQuery)
                        addQueryParameter("limit", limit.toString())
                        addQueryParameter("page", (page + 1).toString())
                    }.build()
                }
            }
            logSanitized(custom.name, fullUrl)

            val reqBuilder = Request.Builder()
                .url(fullUrl)
                .header("User-Agent", USER_AGENT)
                .header("Referer", "$base/")

            if (custom.engine == BooruEngine.DANBOORU && customUid.isNotBlank() && customKey.isNotBlank()) {
                reqBuilder.header("Authorization", Credentials.basic(customUid.trim(), customKey.trim()))
            }

            val req = reqBuilder.build()

            return client.newCall(req).await().use { response ->
                val code = response.code
                val body = readBoundedBody(response)
                if (!response.isSuccessful) {
                    checkBlocked(custom.id, custom.name, code, body)
                    if (code == 429) {
                        val retryAfter = parseRetryAfter(response.header("Retry-After"))
                        throw BooruHttpException(sourceKey = custom.id, statusCode = code, retryAfterSec = retryAfter, message = "Rate limited by ${custom.name}")
                    }
                    if (code == 401 || code == 403) {
                        throw BooruAuthException(custom.id, code, "Access denied by ${custom.name} ($code)")
                    }
                    throw BooruHttpException(sourceKey = custom.id, statusCode = code, message = "HTTP $code from ${custom.name}")
                }
                parseSuccessBody(custom.id, custom.name, body, base, customSources)
            }
        }

        if (key == "sankaku") {
            return requestSankaku(tagQuery, page, limit, customSources)
        }

        if (key == "realbooru") {
            val urlBuilder = "https://realbooru.com/index.php".toHttpUrl().newBuilder().apply {
                addQueryParameter("page", "post")
                addQueryParameter("s", "list")
                if (tagQuery.isNotBlank()) addQueryParameter("tags", tagQuery)
                addQueryParameter("pid", (page * (realbooruPageSize.takeIf { it > 0 } ?: PAGE_SIZE)).toString())
            }
            val fullUrl = urlBuilder.build()
            logSanitized(key, fullUrl)

            val req = Request.Builder()
                .url(fullUrl)
                .header("User-Agent", USER_AGENT)
                .header("Referer", "https://realbooru.com/")
                .build()

            return client.newCall(req).await().use { response ->
                val code = response.code
                val body = readBoundedBody(response)
                if (!response.isSuccessful) {
                    checkBlocked("realbooru", SOURCE_REALBOORU, code, body)
                    if (code == 429) {
                        val retryAfter = parseRetryAfter(response.header("Retry-After"))
                        throw BooruHttpException(sourceKey = "realbooru", statusCode = code, retryAfterSec = retryAfter, message = "Rate limited by Realbooru")
                    }
                    if (code == 401 || code == 403) {
                        throw BooruAuthException(sourceKey = "realbooru", statusCode = code, message = "Access denied by Realbooru ($code)")
                    }
                    throw BooruHttpException(sourceKey = "realbooru", statusCode = code, message = "HTTP $code from Realbooru")
                }
                blockedUntil.remove("realbooru")
                RealbooruHtmlParser.parse(body, false).also { items ->
                    if (items.size >= PAGE_SIZE && items.size > realbooruPageSize) realbooruPageSize = items.size
                }
            }
        }

        if (key == "gelbooru" && (credentials.gelbooruUserId.isBlank() || credentials.gelbooruApiKey.isBlank())) {
            throw BooruAuthException(sourceKey = "gelbooru", statusCode = 401, message = "Authentication required for Gelbooru (API Key & User ID needed)")
        }

        if (key == "rule34" && (credentials.rule34UserId.isBlank() || credentials.rule34ApiKey.isBlank())) {
            throw BooruAuthException(sourceKey = "rule34", statusCode = 401, message = "Authentication required for Rule34 (API Key & User ID needed)")
        }

        val baseUrl = when (key) {
            "safebooru" -> "https://safebooru.org/index.php?page=dapi&s=post&q=index&json=1"
            "yande"     -> "https://yande.re/post.json"
            "konachan"  -> "https://konachan.com/post.json"
            "tbib"      -> "https://tbib.org/index.php?page=dapi&s=post&q=index&json=1"
            "gelbooru"  -> "https://gelbooru.com/index.php?page=dapi&s=post&q=index&json=1"
            "rule34"    -> "https://api.rule34.xxx/index.php?page=dapi&s=post&q=index&json=1"
            else        -> error("Unknown source: $key")
        }

        val urlBuilder = baseUrl.toHttpUrl().newBuilder()

        if (tagQuery.isNotBlank()) {
            urlBuilder.addQueryParameter("tags", tagQuery)
        }

        urlBuilder.addQueryParameter("limit", limit.toString())

        when (key) {
            "yande", "konachan" -> urlBuilder.addQueryParameter("page", (page + 1).toString())
            else                -> urlBuilder.addQueryParameter("pid", page.toString())
        }

        if (key == "gelbooru") {
            urlBuilder.addQueryParameter("api_key", credentials.gelbooruApiKey.trim())
            urlBuilder.addQueryParameter("user_id", credentials.gelbooruUserId.trim())
        } else if (key == "rule34") {
            urlBuilder.addQueryParameter("api_key", credentials.rule34ApiKey.trim())
            urlBuilder.addQueryParameter("user_id", credentials.rule34UserId.trim())
        }

        val fullUrl = urlBuilder.build()
        logSanitized(key, fullUrl)

        val reqBuilder = Request.Builder()
            .url(fullUrl)
            .header("User-Agent", USER_AGENT)

        when (key) {
            "gelbooru"  -> reqBuilder.header("Referer", "https://gelbooru.com/")
            "rule34"    -> reqBuilder.header("Referer", "https://rule34.xxx/")
            "safebooru" -> reqBuilder.header("Referer", "https://safebooru.org/")
            "tbib"      -> reqBuilder.header("Referer", "https://tbib.org/")
            "yande"     -> reqBuilder.header("Referer", "https://yande.re/")
            "konachan"  -> reqBuilder.header("Referer", "https://konachan.com/")
        }

        val req = reqBuilder.build()

        return client.newCall(req).await().use { response ->
            val code = response.code
            val body = readBoundedBody(response)

            if (!response.isSuccessful) {
                checkBlocked(key, getSourceDisplayName(key, customSources), code, body)
                if (code == 401 || code == 403) {
                    throw BooruAuthException(
                        sourceKey = key,
                        statusCode = code,
                        message = "Access denied ($code) for ${getSourceDisplayName(key, customSources)}"
                    )
                }
                if (code == 429) {
                    val retryAfter = parseRetryAfter(response.header("Retry-After"))
                    throw BooruHttpException(
                        sourceKey = key,
                        statusCode = code,
                        retryAfterSec = retryAfter,
                        message = "Rate limited by ${getSourceDisplayName(key, customSources)}"
                    )
                }
                throw BooruHttpException(
                    sourceKey = key,
                    statusCode = code,
                    message = "HTTP $code from ${getSourceDisplayName(key, customSources)}"
                )
            }

            val trimmedBody = body.trimStart()
            val looksLikeData = trimmedBody.startsWith("[") || trimmedBody.startsWith("{") || trimmedBody.startsWith("<?xml") || trimmedBody.startsWith("<posts")
            if (!looksLikeData && (
                body.contains("Access denied", ignoreCase = true) ||
                body.contains("Authentication failed", ignoreCase = true) ||
                body.contains("api_key is invalid", ignoreCase = true) ||
                body.contains("invalid api key", ignoreCase = true) ||
                body.contains("user_id is invalid", ignoreCase = true) ||
                body.contains("invalid user id", ignoreCase = true) ||
                body.contains("login failed", ignoreCase = true) ||
                body.contains("Missing authentication", ignoreCase = true))
            ) {
                throw BooruAuthException(
                    sourceKey = key,
                    statusCode = 401,
                    message = "Invalid credentials for ${getSourceDisplayName(key, customSources)}"
                )
            }

            blockedUntil.remove(key)
            parseSuccessBody(key, getSourceDisplayName(key, customSources), body, "", customSources)
        }
    }

    suspend fun fetchRealbooruScore(postId: String): Int? {
        val cleanId = postId.trim()
        if (cleanId.isBlank() || !cleanId.all(Char::isDigit)) return null
        realbooruScores[cleanId]?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                val url = "https://realbooru.com/index.php".toHttpUrl().newBuilder()
                    .addQueryParameter("page", "post")
                    .addQueryParameter("s", "view")
                    .addQueryParameter("id", cleanId)
                    .build()
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Referer", "https://realbooru.com/")
                    .build()
                client.newCall(req).await().use { response ->
                    if (!response.isSuccessful) return@use null
                    val reader = response.body.charStream().buffered()
                    val sb = StringBuilder(8192)
                    var parsed: Int? = null
                    while (sb.length < 48_000) {
                        val line = reader.readLine() ?: break
                        if (line.contains("psc$cleanId")) {
                            parsed = parseRealbooruPostScore(line, cleanId)
                            if (parsed != null) break
                        }
                        sb.append(line).append('\n')
                    }
                    (parsed ?: parseRealbooruPostScore(sb.toString(), cleanId))?.also { value ->
                        if (realbooruScores.size > MAX_REALBOORU_SCORES) realbooruScores.clear()
                        realbooruScores[cleanId] = value
                    }
                }
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (_: Exception) {
                null
            }
        }
    }

    internal fun parseRealbooruPostScore(html: String, postId: String): Int? =
        BooruResponseParser.parseRealbooruPostScore(html, postId)

    private suspend fun requestSankaku(
        tagQuery: String,
        page: Int,
        limit: Int,
        customSources: List<CustomBooruSource>
    ): List<RemoteMedia> {
        val cursorKey = "$tagQuery#$page"
        val nextCursor = if (page > 0) {
            sankakuCursors[cursorKey] ?: return emptyList()
        } else {
            sankakuCursors.remove("$tagQuery#1")
            null
        }
        val urlBuilder = "https://sankakuapi.com/v2/posts/keyset".toHttpUrl().newBuilder()
            .addQueryParameter("limit", limit.toString())
        if (tagQuery.isNotBlank()) {
            urlBuilder.addQueryParameter("tags", tagQuery)
        }
        if (!nextCursor.isNullOrBlank()) {
            urlBuilder.addQueryParameter("next", nextCursor)
        }
        val fullUrl = urlBuilder.build()
        logSanitized("sankaku", fullUrl)

        val req = Request.Builder()
            .url(fullUrl)
            .header("User-Agent", SANKAKU_USER_AGENT)
            .header("Accept", "application/vnd.sankaku.api+json;v=2")
            .build()

        return client.newCall(req).await().use { response ->
            val code = response.code
            val body = readBoundedBody(response)
            if (!response.isSuccessful) {
                checkBlocked("sankaku", SOURCE_SANKAKU, code, body)
                if (code == 401 || code == 403) {
                    throw BooruAuthException("sankaku", code, "Access denied by $SOURCE_SANKAKU ($code)")
                }
                if (code == 429) {
                    val retryAfter = parseRetryAfter(response.header("Retry-After"))
                    throw BooruHttpException(sourceKey = "sankaku", statusCode = code, retryAfterSec = retryAfter, message = "Rate limited by $SOURCE_SANKAKU")
                }
                throw BooruHttpException(sourceKey = "sankaku", statusCode = code, message = "HTTP $code from $SOURCE_SANKAKU")
            }
            blockedUntil.remove("sankaku")
            val trimmed = body.trim()
            if (trimmed.startsWith("{")) {
                runCatching { JSONObject(trimmed).optJSONObject("meta")?.optClean("next") }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?.let { cursor ->
                        if (sankakuCursors.size > MAX_SANKAKU_CURSORS) sankakuCursors.clear()
                        sankakuCursors["$tagQuery#${page + 1}"] = cursor
                    }
            }
            parseSuccessBody("sankaku", SOURCE_SANKAKU, body, "https://chan.sankakucomplex.com", customSources)
        }
    }

    private fun parseRetryAfter(headerValue: String?): Int? {
        if (headerValue.isNullOrBlank()) return null
        headerValue.trim().toIntOrNull()?.let { return it }
        return runCatching {
            val date = DateTimeFormatter.RFC_1123_DATE_TIME.parse(headerValue.trim(), Instant::from)
            val diffSec = date.epochSecond - Instant.now().epochSecond
            if (diffSec > 0) diffSec.toInt() else null
        }.getOrNull()
    }

    private fun readBoundedBody(response: okhttp3.Response): String {
        val body = response.body
        val contentLength = body.contentLength()
        if (contentLength > MAX_API_RESPONSE_BYTES) {
            throw BooruException("Response size exceeds limit")
        }
        val source = body.source()
        source.request(MAX_API_RESPONSE_BYTES + 1L)
        if (source.buffer.size > MAX_API_RESPONSE_BYTES) {
            throw BooruException("Response size exceeds limit")
        }
        return source.readUtf8()
    }

    private fun logSanitized(key: String, url: HttpUrl) {
        if (!Log.isLoggable(TAG, Log.DEBUG)) return
        val builder = url.newBuilder().username("").password("")
        for (paramName in url.queryParameterNames) {
            val lower = paramName.lowercase()
            if (SENSITIVE_URL_KEYS.any { lower.contains(it) }) {
                builder.setQueryParameter(paramName, "[REDACTED]")
            }
        }
        val sanitized = builder.build()
        Log.d(TAG, "[$key] GET $sanitized")
    }

    private fun sanitizeErrorMessage(msg: String?): String = Companion.sanitizeErrorMessage(msg)

    private fun parseSuccessBody(
        key: String,
        displayName: String,
        body: String,
        customBaseUrl: String,
        customSources: List<CustomBooruSource>
    ): List<RemoteMedia> = BooruResponseParser.parseSuccessBody(key, displayName, body, customBaseUrl, customSources)

    internal fun parseResponse(
        key: String,
        body: String,
        noAi: Boolean,
        customBaseUrl: String = "",
        customSources: List<CustomBooruSource> = emptyList()
    ): List<RemoteMedia> = BooruResponseParser.parseResponse(key, body, noAi, customBaseUrl, customSources)
}
