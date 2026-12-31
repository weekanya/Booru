package com.booru.app.core.model

import java.util.UUID
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject

enum class BooruEngine(val displayName: String) {
    GELBOORU("Gelbooru / DAPI (index.php)"),
    MOEBOORU("Moebooru (post.json)"),
    DANBOORU("Danbooru / e621 (posts.json)")
}

fun sanitizeBooruBaseUrl(raw: String): String {
    var url = raw.trim().substringBefore('#').substringBefore('?').trimEnd('/')
    val parsed = url.toHttpUrlOrNull()
    if (parsed != null && (parsed.username.isNotEmpty() || parsed.password.isNotEmpty())) {
        url = parsed.newBuilder().username("").password("").query(null).fragment(null).build().toString().trimEnd('/')
    }
    val suffixes = listOf(
        "/posts.json", "/posts.xml", "/posts",
        "/post.json", "/post.xml", "/post",
        "/index.php"
    )
    for (suffix in suffixes) {
        if (url.endsWith(suffix, ignoreCase = true)) {
            url = url.substring(0, url.length - suffix.length).trimEnd('/')
            break
        }
    }
    return url
}

private fun isPrivateOrLocalHost(host: String): Boolean {
    val clean = host.trim().lowercase().trimEnd('.')
    if (clean.isEmpty() || clean == "localhost" || clean.endsWith(".localhost") || clean.endsWith(".local")) return true
    if (clean.contains(':')) {
        val addr = runCatching { java.net.InetAddress.getByName("[$clean]") }.getOrNull() ?: return true
        val bytes = addr.address
        if (bytes.size == 4) {
            val a = bytes[0].toInt() and 0xFF
            val b = bytes[1].toInt() and 0xFF
            return a == 0 || a == 10 || a == 127 ||
                (a == 100 && b in 64..127) ||
                (a == 169 && b == 254) ||
                (a == 172 && b in 16..31) ||
                (a == 192 && b == 168) ||
                a >= 224
        }
        return addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress || addr.isMulticastAddress ||
            (bytes.size == 16 && (bytes[0].toInt() and 0xFE) == 0xFC)
    }
    val parts = clean.split('.')
    if (parts.size == 4 && parts.all { p -> p.isNotEmpty() && p.all(Char::isDigit) && (p.toIntOrNull() ?: 256) in 0..255 }) {
        val a = parts[0].toInt()
        val b = parts[1].toInt()
        return a == 0 || a == 10 || a == 127 ||
            (a == 100 && b in 64..127) ||
            (a == 169 && b == 254) ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168) ||
            a >= 224
    }
    return !clean.contains('.')
}

fun isHttpsBooruUrl(raw: String): Boolean {
    val trimmed = raw.trim()
    val rawParsed = trimmed.toHttpUrlOrNull() ?: return false
    if (rawParsed.username.isNotEmpty() || rawParsed.password.isNotEmpty()) return false
    val clean = sanitizeBooruBaseUrl(trimmed)
    val parsed = clean.toHttpUrlOrNull() ?: return false
    if (!parsed.isHttps || parsed.host.isBlank()) return false
    if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return false
    return !isPrivateOrLocalHost(parsed.host)
}

fun isBuiltInSourceName(name: String): Boolean {
    val clean = name.trim().lowercase()
    val builtIns = setOf(
        "all sources",
        "all",
        "recommendations",
        "rule34",
        "gelbooru",
        "realbooru",
        "tbib",
        "yande",
        "yande.re",
        "konachan",
        "safebooru"
    )
    return clean in builtIns
}

data class CustomBooruSource(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val baseUrl: String,
    val engine: BooruEngine = BooruEngine.GELBOORU,
    val enabled: Boolean = true
) {
    val key: String get() = if (id.startsWith("custom_")) id else "custom_$id"
    val cleanBaseUrl: String get() = sanitizeBooruBaseUrl(baseUrl)
    val isHttps: Boolean get() = isHttpsBooruUrl(baseUrl)

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("baseUrl", cleanBaseUrl)
        put("engine", engine.name)
        put("enabled", enabled)
    }

    companion object {
        fun create(
            name: String,
            baseUrl: String,
            engine: BooruEngine,
            enabled: Boolean = true
        ): CustomBooruSource {
            return CustomBooruSource(
                id = UUID.randomUUID().toString(),
                name = name.trim(),
                baseUrl = sanitizeBooruBaseUrl(baseUrl),
                engine = engine,
                enabled = enabled
            )
        }

        fun fromJson(json: JSONObject): CustomBooruSource? {
            val id = if (json.isNull("id")) "" else json.optString("id")
            if (id.isBlank()) return null
            val name = if (json.isNull("name")) "" else json.optString("name")
            if (name.isBlank()) return null
            val baseUrl = if (json.isNull("baseUrl")) "" else json.optString("baseUrl")
            if (baseUrl.isBlank()) return null
            val engineName = if (json.isNull("engine")) BooruEngine.GELBOORU.name else json.optString("engine", BooruEngine.GELBOORU.name)
            val engine = runCatching { BooruEngine.valueOf(engineName) }.getOrDefault(BooruEngine.GELBOORU)
            val enabled = json.optBoolean("enabled", true)
            return CustomBooruSource(
                id = id,
                name = name,
                baseUrl = sanitizeBooruBaseUrl(baseUrl),
                engine = engine,
                enabled = enabled
            )
        }
    }
}
