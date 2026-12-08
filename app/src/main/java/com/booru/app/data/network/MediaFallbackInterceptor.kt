package com.booru.app.data.network

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.IOException

class MediaFallbackInterceptor(
    private val allowThumbnail: Boolean,
    private val allowSample: Boolean = true
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        if (response.code != 404) return response

        val candidates = candidatesFor(request.url.toString(), allowThumbnail, allowSample)
        if (candidates.isEmpty()) return response

        response.close()
        for (candidate in candidates) {
            val parsedCandidate = candidate.toHttpUrlOrNull() ?: continue
            try {
                val alternative = chain.proceed(request.newBuilder().url(parsedCandidate).build())
                val contentType = alternative.header("Content-Type")?.lowercase() ?: ""
                val isNonMediaPage = contentType.startsWith("text/") || contentType.contains("json") || contentType.contains("xml")
                if (alternative.isSuccessful && !isNonMediaPage) return alternative
                alternative.close()
            } catch (e: IOException) {
                if (chain.call().isCanceled()) throw e
            }
        }
        return response.newBuilder()
            .body(ByteArray(0).toResponseBody(null))
            .build()
    }

    companion object {
        private val FALLBACK_HOSTS = listOf("realbooru.com", "safebooru.org", "tbib.org", "gelbooru.com", "rule34.xxx")
        private val IMAGE_EXTENSIONS = listOf("jpeg", "jpg", "png", "gif", "webp")
        private val VIDEO_EXTENSIONS = setOf("mp4", "webm", "mkv", "mov")

        fun candidatesFor(url: String, allowThumbnail: Boolean, allowSample: Boolean = true): List<String> {
            val parsed = url.toHttpUrlOrNull() ?: return emptyList()
            val host = parsed.host.lowercase()
            if (FALLBACK_HOSTS.none { host == it || host.endsWith(".$it") }) return emptyList()
            val query = if (url.contains("?")) "?" + url.substringAfter("?") else ""
            val cleanUrl = url.substringBefore("?").substringBefore("#")
            val lastSegment = cleanUrl.substringAfterLast("/")
            val extension = if (lastSegment.contains(".")) lastSegment.substringAfterLast(".").lowercase() else ""
            if (extension in VIDEO_EXTENSIONS) return emptyList()

            val candidates = LinkedHashSet<String>()
            when {
                cleanUrl.contains("/samples/") && cleanUrl.contains("/sample_") -> {
                    val sampleName = cleanUrl.substringAfterLast("/sample_")
                    val filename = sampleName.substringBeforeLast(".", sampleName)
                    val sampleDir = cleanUrl.substringBeforeLast("/sample_")
                    val imageDir = sampleDir.replace("/samples/", "/images/")
                    IMAGE_EXTENSIONS.forEach { candidates.add("$imageDir/$filename.$it$query") }
                    if (allowThumbnail) {
                        candidates.add("${sampleDir.replace("/samples/", "/thumbnails/")}/thumbnail_$filename.jpg$query")
                    }
                }
                cleanUrl.contains("/images/") && lastSegment.isNotBlank() -> {
                    val filename = lastSegment.substringBeforeLast(".", lastSegment)
                    val imageDir = cleanUrl.substringBeforeLast("/")
                    IMAGE_EXTENSIONS.forEach { candidates.add("$imageDir/$filename.$it$query") }
                    if (allowSample) {
                        candidates.add("${imageDir.replace("/images/", "/samples/")}/sample_$filename.jpg$query")
                    }
                    if (allowThumbnail) {
                        candidates.add("${imageDir.replace("/images/", "/thumbnails/")}/thumbnail_$filename.jpg$query")
                    }
                }
                cleanUrl.contains("/thumbnails/") && cleanUrl.contains("/thumbnail_") -> {
                    val thumbName = cleanUrl.substringAfterLast("/thumbnail_")
                    val filename = thumbName.substringBeforeLast(".", thumbName)
                    val thumbDir = cleanUrl.substringBeforeLast("/thumbnail_")
                    listOf("jpg", "jpeg", "png").forEach { candidates.add("$thumbDir/thumbnail_$filename.$it$query") }
                }
            }
            candidates.remove(url)
            return candidates.toList()
        }
    }
}
