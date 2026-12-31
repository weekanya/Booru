package com.booru.app.core.booru

import android.util.Log
import com.booru.app.core.model.BooruEngine
import com.booru.app.core.model.CustomBooruSource
import com.booru.app.core.model.TagSuggestion
import com.booru.app.core.network.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject

internal class BooruAutocomplete(
    private val client: OkHttpClient,
    private val readBoundedBody: (Response) -> String,
    private val sanitizeErrorMessage: (String?) -> String
) {
    companion object {
        private val LABEL_COUNT = Regex("\\((\\d+)\\)\\s*$")
    }

    suspend fun getTagSuggestions(
        source: String,
        query: String,
        customSources: List<CustomBooruSource> = emptyList()
    ): List<TagSuggestion> = withContext(Dispatchers.IO) {
        val q = query.trim().lowercase().replace(' ', '_')
        if (q.length < 2) return@withContext emptyList()

        val customMatch = customSources.find { it.id == source || it.key == source }
        if (customMatch != null && (!customMatch.enabled || !customMatch.isHttps)) {
            return@withContext emptyList()
        }

        val suggestions = try {
            if (customMatch != null) {
                val base = customMatch.cleanBaseUrl
                when (customMatch.engine) {
                    BooruEngine.DANBOORU -> {
                        if (base.contains("e621") || base.contains("e926")) {
                            fetchE621Suggestions(base, q)
                        } else {
                            fetchDanbooruSuggestions(base, q)
                        }
                    }
                    BooruEngine.MOEBOORU -> fetchMoebooruSuggestions(base, q)
                    BooruEngine.GELBOORU -> fetchGelbooruSuggestions(base, q)
                }
            } else {
                when {
                    source == BooruRepository.SOURCE_GELBOORU -> fetchGelbooruSuggestions("https://gelbooru.com", q)
                    source == BooruRepository.SOURCE_SANKAKU -> fetchSankakuSuggestions(q)
                    source == BooruRepository.SOURCE_YANDE -> fetchMoebooruSuggestions("https://yande.re", q)
                    source == BooruRepository.SOURCE_KONACHAN -> fetchMoebooruSuggestions("https://konachan.com", q)
                    source == BooruRepository.SOURCE_SAFEBOORU -> withGelbooruCategories(q) { fetchRule34StyleSuggestions("https://safebooru.org/autocomplete.php", q) }
                    else -> withGelbooruCategories(q) { fetchRule34StyleSuggestions("https://api.rule34.xxx/autocomplete.php", q) }
                }
            }
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (e: Exception) {
            Log.w(BooruRepository.TAG, "Tag suggestions failed: ${sanitizeErrorMessage(e.message)}")
            emptyList()
        }

        suggestions
            .filter { it.value.isNotBlank() }
            .distinctBy { it.value.lowercase() }
            .sortedWith(
                compareByDescending<TagSuggestion> { it.value.equals(q, ignoreCase = true) }
                    .thenByDescending { it.value.startsWith(q, ignoreCase = true) }
                    .thenByDescending { it.count }
            )
            .take(15)
    }

    private suspend fun fetchJsonArray(url: HttpUrl, referer: String? = null): JSONArray? {
        val builder = Request.Builder().url(url).header("User-Agent", BooruRepository.USER_AGENT)
        if (referer != null) builder.header("Referer", referer)
        return client.newCall(builder.build()).await().use { response ->
            if (!response.isSuccessful) return@use null
            val body = readBoundedBody(response).trim()
            if (!body.startsWith("[")) return@use null
            runCatching { JSONArray(body) }.getOrNull()
        }
    }

    private fun parseAutocompleteArray(arr: JSONArray?, countKeys: List<String>, typeKeys: List<String>): List<TagSuggestion> {
        if (arr == null) return emptyList()
        val list = mutableListOf<TagSuggestion>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val value = o.optString("value").ifBlank { o.optString("name") }
            if (value.isBlank()) continue
            val label = o.optString("label").ifBlank { value }
            val count = countKeys.firstNotNullOfOrNull { k ->
                if (o.has(k)) o.optString(k).replace(",", "").toIntOrNull() else null
            } ?: label.takeIf { it != value }?.let { LABEL_COUNT.find(it)?.groupValues?.get(1)?.toIntOrNull() } ?: 0
            val type = typeKeys.firstNotNullOfOrNull { k ->
                o.optString(k).takeIf { it.isNotBlank() && it != "null" }
            }.orEmpty()
            list.add(TagSuggestion(value, label, count, type))
        }
        return list
    }

    private fun categoryName(type: Int): String = when (type) {
        1 -> "artist"
        3 -> "copyright"
        4 -> "character"
        5 -> "meta"
        else -> "general"
    }

    private suspend fun fetchDanbooruSuggestions(base: String, q: String): List<TagSuggestion> {
        val url = "$base/autocomplete.json".toHttpUrl().newBuilder()
            .addQueryParameter("search[query]", q)
            .addQueryParameter("search[type]", "tag_query")
            .addQueryParameter("limit", "15")
            .build()
        return parseAutocompleteArray(fetchJsonArray(url), listOf("post_count"), listOf("category")).map { s ->
            s.type.toIntOrNull()?.let { s.copy(type = categoryName(it)) } ?: s
        }
    }

    private suspend fun fetchE621Suggestions(base: String, q: String): List<TagSuggestion> {
        val url = "$base/tags/autocomplete.json".toHttpUrl().newBuilder()
            .addQueryParameter("search[name_matches]", q)
            .addQueryParameter("limit", "15")
            .build()
        val arr = fetchJsonArray(url, "$base/") ?: return emptyList()
        val list = mutableListOf<TagSuggestion>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("name")
            if (name.isBlank()) continue
            val type = when (o.optInt("category", 0)) {
                1 -> "artist"
                3 -> "copyright"
                4 -> "character"
                5 -> "species"
                7 -> "meta"
                else -> "general"
            }
            list.add(TagSuggestion(name, name, o.optInt("post_count", 0), type))
        }
        return list
    }

    private suspend fun fetchMoebooruSuggestions(base: String, q: String): List<TagSuggestion> {
        val url = "$base/tag.json".toHttpUrl().newBuilder()
            .addQueryParameter("name", "$q*")
            .addQueryParameter("order", "count")
            .addQueryParameter("limit", "15")
            .build()
        val arr = fetchJsonArray(url, "$base/") ?: return emptyList()
        val list = mutableListOf<TagSuggestion>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("name")
            if (name.isNotBlank()) list.add(TagSuggestion(name, name, o.optInt("count", 0), categoryName(o.optInt("type", 0))))
        }
        return list
    }

    private suspend fun fetchGelbooruSuggestions(base: String, q: String): List<TagSuggestion> {
        val url = "$base/index.php".toHttpUrl().newBuilder()
            .addQueryParameter("page", "autocomplete2")
            .addQueryParameter("term", q)
            .build()
        return parseAutocompleteArray(fetchJsonArray(url, "$base/"), listOf("post_count", "total"), listOf("category", "type"))
    }

    private suspend fun fetchSankakuSuggestions(q: String): List<TagSuggestion> {
        val url = "https://sankakuapi.com/tags/autosuggestCreating".toHttpUrl().newBuilder()
            .addQueryParameter("tag", q)
            .addQueryParameter("show_meta", "1")
            .build()
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", BooruRepository.SANKAKU_USER_AGENT)
            .header("Accept", "application/vnd.sankaku.api+json;v=2")
            .build()
        val arr = client.newCall(req).await().use { response ->
            if (!response.isSuccessful) return@use null
            val body = readBoundedBody(response).trim()
            if (!body.startsWith("[")) return@use null
            runCatching { JSONArray(body) }.getOrNull()
        } ?: return emptyList()
        val list = mutableListOf<TagSuggestion>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val value = o.optClean("tagName").ifBlank { o.optClean("name") }
            if (value.isBlank()) continue
            val label = o.optClean("name_en").ifBlank { value }
            val count = o.optInt("post_count", o.optInt("count", 0))
            val type = when (o.optInt("type", 0)) {
                1 -> "artist"
                2, 3 -> "copyright"
                4 -> "character"
                5, 8, 9 -> "meta"
                else -> "general"
            }
            list.add(TagSuggestion(value, label, count, type))
        }
        return list
    }

    private suspend fun fetchRule34StyleSuggestions(endpoint: String, q: String): List<TagSuggestion> {
        val url = endpoint.toHttpUrl().newBuilder().addQueryParameter("q", q).build()
        return parseAutocompleteArray(fetchJsonArray(url), listOf("total", "post_count"), listOf("type", "category"))
    }

    private suspend fun withGelbooruCategories(
        q: String,
        primary: suspend () -> List<TagSuggestion>
    ): List<TagSuggestion> = coroutineScope {
        val categories = async {
            runCatching {
                fetchGelbooruSuggestions("https://gelbooru.com", q)
                    .filter { it.type.isNotBlank() }
                    .associate { it.value.lowercase() to it.type }
            }.getOrDefault(emptyMap())
        }
        val list = primary()
        val catMap = categories.await()
        list.map { s ->
            if (s.type.isBlank()) catMap[s.value.lowercase()]?.let { s.copy(type = it) } ?: s else s
        }
    }

}
