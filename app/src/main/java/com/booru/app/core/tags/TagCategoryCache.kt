package com.booru.app.core.tags

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.booru.app.core.model.BooruCredentials
import com.booru.app.core.network.NetworkClient
import com.booru.app.core.network.await
import com.booru.app.feature.shell.BooruApp
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

object TagCategoryCache {
    private const val TAG = "TagCategoryCache"
    private const val FILE_NAME = "tag_categories.json"
    private const val SCHEMA_KEY = "__schema_v__"
    private const val SCHEMA_VERSION = 2
    private const val BATCH_SIZE = 100
    private const val MAX_ENTRIES = 40_000
    private const val UNKNOWN = -1
    private const val FAILURE_BACKOFF_MS = 10 * 60 * 1000L
    private const val FALLBACK_BATCH = 24
    private const val FALLBACK_PARALLELISM = 4

    private const val MAX_BATCH_URL_CHARS = 1800
    private const val MAX_FALLBACK_CHECKED = 10_000

    private val categories: MutableMap<String, Int> = java.util.Collections.synchronizedMap(LinkedHashMap())
    private val loadMutex = Mutex()
    private val writeMutex = Mutex()
    @Volatile private var loaded = false
    @Volatile private var file: File? = null
    @Volatile private var pausedUntil = 0L
    @Volatile private var primaryPausedUntil = 0L
    @Volatile private var e621PausedUntil = 0L
    @Volatile private var sankakuPausedUntil = 0L
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val fallbackChecked = ConcurrentHashMap.newKeySet<String>()

    private const val LOOKUP_USER_AGENT = "BooruApp/7.0 (Android; +https://github.com/weekanya/Booru)"
    private const val SANKAKU_USER_AGENT = "SCClient/1.0"
    private val TAG_ELEMENT = Regex("<tag\\s[^>]*>")
    private val ATTRIBUTE = Regex("(\\w+)=\"([^\"]*)\"")

    var version by mutableIntStateOf(0)
        private set

    var lookupFailed by mutableStateOf(false)
        private set

    fun clearBackoff() {
        pausedUntil = 0L
        primaryPausedUntil = 0L
        e621PausedUntil = 0L
        sankakuPausedUntil = 0L
        fallbackChecked.clear()
    }

    fun init(context: Context) {
        val next = File(context.applicationContext.filesDir, FILE_NAME)
        if (file != next) {
            file = next
            loaded = false
        }
    }

    fun hint(tag: String): String = when (categories[tag.lowercase()]) {
        0 -> "general"
        1 -> "artist"
        3 -> "copyright"
        4 -> "character"
        5 -> "meta"
        else -> ""
    }

    fun seed(entries: Map<String, Int>) {
        if (entries.isEmpty()) return
        var changed = false
        synchronized(categories) {
            for ((raw, cat) in entries) {
                if (cat !in setOf(0, 1, 3, 4, 5)) continue
                val name = raw.trim().lowercase()
                if (name.isBlank() || name == SCHEMA_KEY) continue
                val prev = categories[name]
                if (prev == null || prev == UNKNOWN || (prev == 0 && cat != 0)) {
                    categories[name] = cat
                    changed = true
                }
            }
        }
        if (changed) {
            version++
        }
    }

    suspend fun ensureLoaded() {
        if (loaded) return
        loadMutex.withLock {
            if (loaded) return
            val f = file ?: return
            var needsResave = false
            withContext(Dispatchers.IO) {
                runCatching {
                    if (!f.exists()) return@runCatching
                    val obj = JSONObject(f.readText())
                    val schema = obj.optInt(SCHEMA_KEY, 1)
                    val dropUnknown = schema < SCHEMA_VERSION
                    if (dropUnknown) needsResave = true
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (k == SCHEMA_KEY) continue
                        val v = obj.optInt(k, UNKNOWN)
                        if (dropUnknown && v == UNKNOWN) continue
                        val existing = categories[k]
                        if (existing == null || existing == UNKNOWN) {
                            categories[k] = v
                        }
                    }
                }.onFailure { Log.w(TAG, "Failed to read tag categories", it) }
            }
            loaded = true
            if (needsResave) persist()
        }
    }

    private fun chunkByUrlBudget(tags: List<String>): List<List<String>> {
        val batches = mutableListOf<List<String>>()
        var current = mutableListOf<String>()
        var chars = 0
        for (tag in tags) {
            val cost = tag.length * 3 + 1
            if (current.isNotEmpty() && (current.size >= BATCH_SIZE || chars + cost > MAX_BATCH_URL_CHARS)) {
                batches.add(current)
                current = mutableListOf()
                chars = 0
            }
            current.add(tag)
            chars += cost
        }
        if (current.isNotEmpty()) batches.add(current)
        return batches
    }

    suspend fun resolve(
        tags: Collection<String>,
        sourceKey: String = "",
        credentials: BooruCredentials? = null,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Boolean {
        ensureLoaded()
        if (System.currentTimeMillis() < pausedUntil) return false
        val missing = tags.asSequence()
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() && !it.contains(',') && !categories.containsKey(it) }
            .distinct()
            .filter { inFlight.add(it) }
            .toList()
        if (missing.isEmpty()) return false

        val batches = chunkByUrlBudget(missing)
        var changed = false
        try {
            for ((index, batch) in batches.withIndex()) {
                val now = System.currentTimeMillis()
                val unresolved = batch.toMutableList()
                var anyProviderSucceeded = false

                val primary = if (now < primaryPausedUntil) null else fetchFromDanbooru(unresolved)
                if (primary != null) {
                    anyProviderSucceeded = true
                    val nextUnresolved = mutableListOf<String>()
                    for (name in unresolved) {
                        val cat = primary[name]
                        if (cat != null) {
                            categories[name] = cat
                            changed = true
                        } else {
                            nextUnresolved.add(name)
                        }
                    }
                    unresolved.clear()
                    unresolved.addAll(nextUnresolved)
                } else if (now >= primaryPausedUntil) {
                    primaryPausedUntil = now + FAILURE_BACKOFF_MS
                }

                if (unresolved.isNotEmpty() && credentials != null) {
                    val nativeMap = fetchFromNativeSource(sourceKey, unresolved, credentials)
                    if (nativeMap != null) {
                        anyProviderSucceeded = true
                        val nextUnresolved = mutableListOf<String>()
                        for (name in unresolved) {
                            val cat = nativeMap[name]
                            if (cat != null) {
                                categories[name] = cat
                                changed = true
                            } else {
                                nextUnresolved.add(name)
                            }
                        }
                        unresolved.clear()
                        unresolved.addAll(nextUnresolved)
                    }
                }

                if (unresolved.isNotEmpty() && System.currentTimeMillis() >= e621PausedUntil) {
                    val e621Map = fetchFromE621(unresolved)
                    if (e621Map != null) {
                        anyProviderSucceeded = true
                        val nextUnresolved = mutableListOf<String>()
                        for (name in unresolved) {
                            val cat = e621Map[name]
                            if (cat != null) {
                                categories[name] = cat
                                changed = true
                            } else {
                                nextUnresolved.add(name)
                            }
                        }
                        unresolved.clear()
                        unresolved.addAll(nextUnresolved)
                    } else {
                        e621PausedUntil = System.currentTimeMillis() + FAILURE_BACKOFF_MS
                    }
                }

                if (unresolved.isNotEmpty()) {
                    val pending = unresolved.filterNot { it in fallbackChecked }.take(FALLBACK_BATCH)
                    if (pending.isNotEmpty()) {
                        val secondary = if (System.currentTimeMillis() >= sankakuPausedUntil) {
                            fetchFromSankaku(pending).also {
                                if (it == null) sankakuPausedUntil = System.currentTimeMillis() + FAILURE_BACKOFF_MS
                            }
                        } else {
                            null
                        } ?: fetchFromSafebooru(pending)

                        if (secondary != null) {
                            anyProviderSucceeded = true
                            if (fallbackChecked.size > MAX_FALLBACK_CHECKED) fallbackChecked.clear()
                            fallbackChecked.addAll(secondary.keys)
                            for ((name, category) in secondary) {
                                categories[name] = category
                                changed = true
                            }
                        }
                    }
                }

                if (!anyProviderSucceeded) {
                    pausedUntil = System.currentTimeMillis() + FAILURE_BACKOFF_MS
                    withContext(Dispatchers.Main) { lookupFailed = true }
                    break
                }

                if (lookupFailed) withContext(Dispatchers.Main) { lookupFailed = false }
                onProgress(index + 1, batches.size)
            }
        } finally {
            inFlight.removeAll(missing.toSet())
            if (changed) {
                withContext(kotlinx.coroutines.NonCancellable) {
                    withContext(Dispatchers.Main) { version++ }
                    persist()
                }
            }
        }
        return changed
    }

    private suspend fun fetchFromNativeSource(
        sourceKey: String,
        names: List<String>,
        credentials: BooruCredentials
    ): Map<String, Int>? {
        val key = sourceKey.trim().lowercase()
        return when {
            key == "gelbooru" && credentials.gelbooruApiKey.isNotBlank() && credentials.gelbooruUserId.isNotBlank() ->
                fetchFromGelbooruDapi(
                    "https://gelbooru.com/index.php",
                    names,
                    credentials.gelbooruUserId.trim(),
                    credentials.gelbooruApiKey.trim(),
                    useJson = true
                )
            key == "rule34" && credentials.rule34ApiKey.isNotBlank() && credentials.rule34UserId.isNotBlank() ->
                fetchFromGelbooruDapi(
                    "https://api.rule34.xxx/index.php",
                    names,
                    credentials.rule34UserId.trim(),
                    credentials.rule34ApiKey.trim(),
                    useJson = false
                )
            else -> null
        }
    }

    private suspend fun fetchFromGelbooruDapi(
        endpoint: String,
        names: List<String>,
        userId: String,
        apiKey: String,
        useJson: Boolean
    ): Map<String, Int>? = withContext(Dispatchers.IO) {
        try {
            val wanted = names.toHashSet()
            val urlBuilder = endpoint.toHttpUrl().newBuilder()
                .addQueryParameter("page", "dapi")
                .addQueryParameter("s", "tag")
                .addQueryParameter("q", "index")
                .addQueryParameter("names", names.joinToString(" "))
                .addQueryParameter("limit", names.size.coerceAtMost(100).toString())
                .addQueryParameter("user_id", userId)
                .addQueryParameter("api_key", apiKey)
            if (useJson) urlBuilder.addQueryParameter("json", "1")
            val request = Request.Builder()
                .url(urlBuilder.build())
                .header("User-Agent", LOOKUP_USER_AGENT)
                .build()
            NetworkClient.baseClient.newCall(request).await().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body.string().trim()
                val result = HashMap<String, Int>()
                if (body.startsWith("{") || body.startsWith("[")) {
                    val arr = if (body.startsWith("[")) {
                        JSONArray(body)
                    } else {
                        JSONObject(body).optJSONArray("tag") ?: return@use result
                    }
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val name = org.jsoup.parser.Parser.unescapeEntities(o.optString("name"), true).lowercase()
                        if (name in wanted) {
                            val type = o.optInt("type", -1)
                            if (type in setOf(0, 1, 3, 4, 5)) result[name] = type
                        }
                    }
                    return@use result
                }
                if (!body.contains("<tags")) return@use null
                for (element in TAG_ELEMENT.findAll(body)) {
                    val attrs = ATTRIBUTE.findAll(element.value).associate { it.groupValues[1] to it.groupValues[2] }
                    val found = attrs["name"]?.let { org.jsoup.parser.Parser.unescapeEntities(it, true) }?.lowercase() ?: continue
                    val type = attrs["type"]?.toIntOrNull() ?: continue
                    if (found in wanted && type in setOf(0, 1, 3, 4, 5)) result[found] = type
                }
                result
            }
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (e: Exception) {
            Log.w(TAG, "Native tag lookup failed: ${e.javaClass.simpleName}")
            null
        }
    }

    private suspend fun fetchFromE621(names: List<String>): Map<String, Int>? = withContext(Dispatchers.IO) {
        try {
            val wanted = names.toHashSet()
            val url = "https://e621.net/tags.json".toHttpUrl().newBuilder()
                .addQueryParameter("search[name]", names.joinToString(","))
                .addQueryParameter("limit", names.size.coerceAtMost(100).toString())
                .build()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", LOOKUP_USER_AGENT)
                .build()
            NetworkClient.baseClient.newCall(request).await().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body.string().trim()
                if (!body.startsWith("[")) return@use null
                val arr = JSONArray(body)
                val result = HashMap<String, Int>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val name = o.optString("name").lowercase()
                    if (name !in wanted) continue
                    val mapped = when (o.optInt("category", -1)) {
                        0, 5 -> 0
                        1 -> 1
                        3 -> 3
                        4 -> 4
                        7 -> 5
                        else -> continue
                    }
                    result[name] = mapped
                }
                result
            }
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (e: Exception) {
            Log.w(TAG, "e621 tag lookup failed: ${e.javaClass.simpleName}")
            null
        }
    }

    private suspend fun fetchFromSankaku(names: List<String>): Map<String, Int>? = coroutineScope {
        val permits = Semaphore(FALLBACK_PARALLELISM)
        val answers = names.map { name ->
            async { permits.withPermit { fetchSankakuTag(name) } }
        }.awaitAll()
        if (answers.all { it == null }) return@coroutineScope null
        val result = HashMap<String, Int>()
        for ((name, category) in names.zip(answers)) {
            if (category != null) result[name] = category
        }
        result
    }

    private suspend fun fetchSankakuTag(name: String): Int? = withContext(Dispatchers.IO) {
        try {
            val url = "https://sankakuapi.com/tags".toHttpUrl().newBuilder()
                .addQueryParameter("name", name)
                .addQueryParameter("limit", "5")
                .build()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", SANKAKU_USER_AGENT)
                .header("Accept", "application/vnd.sankaku.api+json;v=2")
                .build()
            NetworkClient.baseClient.newCall(request).await().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body.string().trim()
                if (!body.startsWith("[")) return@use null
                val arr = JSONArray(body)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val tagName = o.optString("tagName").ifBlank { o.optString("name") }.lowercase()
                    if (tagName == name) {
                        val type = when (o.optInt("type", -1)) {
                            0 -> 0
                            1 -> 1
                            2, 3 -> 3
                            4 -> 4
                            5, 8, 9 -> 5
                            else -> UNKNOWN
                        }
                        return@use type
                    }
                }
                UNKNOWN
            }
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (e: Exception) {
            Log.w(TAG, "Sankaku tag lookup failed: ${e.javaClass.simpleName}")
            null
        }
    }

    private suspend fun fetchFromSafebooru(names: List<String>): Map<String, Int>? = coroutineScope {
        val permits = Semaphore(FALLBACK_PARALLELISM)
        val answers = names.map { name ->
            async { permits.withPermit { fetchSafebooruTag(name) } }
        }.awaitAll()
        if (answers.all { it == null }) return@coroutineScope null
        val result = HashMap<String, Int>()
        for ((name, category) in names.zip(answers)) {
            if (category != null) result[name] = category
        }
        result
    }

    private suspend fun fetchSafebooruTag(name: String): Int? = withContext(Dispatchers.IO) {
        try {
            val url = "https://safebooru.org/index.php".toHttpUrl().newBuilder()
                .addQueryParameter("page", "dapi")
                .addQueryParameter("s", "tag")
                .addQueryParameter("q", "index")
                .addQueryParameter("name", name)
                .build()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", LOOKUP_USER_AGENT)
                .build()
            NetworkClient.baseClient.newCall(request).await().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body.string()
                if (!body.contains("<tags")) return@use null
                for (element in TAG_ELEMENT.findAll(body)) {
                    val attrs = ATTRIBUTE.findAll(element.value).associate { it.groupValues[1] to it.groupValues[2] }
                    val found = attrs["name"]?.let { org.jsoup.parser.Parser.unescapeEntities(it, true) }?.lowercase() ?: continue
                    val type = attrs["type"]?.toIntOrNull() ?: continue
                    if (found == name) return@use type
                }
                UNKNOWN
            }
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (e: Exception) {
            Log.w(TAG, "Fallback tag lookup failed: ${e.javaClass.simpleName}")
            null
        }
    }

    private suspend fun fetchFromDanbooru(names: List<String>): Map<String, Int>? = withContext(Dispatchers.IO) {
        try {
            val url = "https://danbooru.donmai.us/tags.json".toHttpUrl().newBuilder()
                .addQueryParameter("search[name_comma]", names.joinToString(","))
                .addQueryParameter("only", "name,category")
                .addQueryParameter("limit", "1000")
                .build()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", LOOKUP_USER_AGENT)
                .build()
            NetworkClient.baseClient.newCall(request).await().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body.string().trim()
                if (!body.startsWith("[")) return@use null
                val arr = JSONArray(body)
                val result = HashMap<String, Int>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val name = o.optString("name").lowercase()
                    if (name.isNotBlank()) result[name] = o.optInt("category", 0)
                }
                result
            }
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (e: Exception) {
            Log.w(TAG, "Tag category lookup failed: ${e.javaClass.simpleName}")
            null
        }
    }

    private suspend fun persist() = writeMutex.withLock {
        withContext(Dispatchers.IO) {
            runCatching {
                val f = file ?: return@runCatching
                val snapshot = synchronized(categories) {
                    val iterator = categories.keys.iterator()
                    var excess = categories.size - MAX_ENTRIES
                    while (excess > 0 && iterator.hasNext()) {
                        iterator.next().let { iterator.remove() }
                        excess--
                    }
                    LinkedHashMap(categories)
                }
                val obj = JSONObject()
                obj.put(SCHEMA_KEY, SCHEMA_VERSION)
                for ((k, v) in snapshot) obj.put(k, v)
                val payload = obj.toString()
                val tmp = File(f.parentFile, "$FILE_NAME.tmp")
                try {
                    tmp.writeText(payload)
                    java.nio.file.Files.move(
                        tmp.toPath(),
                        f.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING
                    )
                } finally {
                    if (tmp.exists()) tmp.delete()
                }
            }.onFailure { Log.w(TAG, "Failed to save tag categories", it) }
        }
    }
}
