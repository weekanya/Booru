package com.booru.app.core.filter

import android.util.Log
import com.booru.app.core.booru.BooruRepository
import com.booru.app.core.model.RemoteMedia
import com.booru.app.core.network.BooruHeaders
import com.booru.app.core.network.MediaFallbackInterceptor
import com.booru.app.core.network.NetworkClient
import com.booru.app.core.network.await
import java.io.ByteArrayOutputStream
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.zip.Inflater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request

object AiImageScanner {
    private const val TAG = "AiImageScanner"
    private const val HEADER_BYTES = 32 * 1024L
    private const val MAX_INFLATE_BYTES = 256 * 1024
    private const val PARALLELISM = 4
    private const val TIMEOUT_MS = 8_000L
    private const val CACHE_SIZE = 4_000

    private val client by lazy {
        NetworkClient.baseClient.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .addInterceptor(MediaFallbackInterceptor(allowThumbnail = false, allowSample = false))
            .build()
    }
    private val permits = Semaphore(PARALLELISM)
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<Boolean?>>()
    private val verdicts: MutableMap<String, Boolean> = Collections.synchronizedMap(
        object : LinkedHashMap<String, Boolean>(256, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?) = size > CACHE_SIZE
        }
    )

    private val strictMarkers = listOf(
        "trainedAlgorithmicMedia",
        "NAI Diffusion",
        "invokeai_metadata",
        "sd-metadata",
        "\"class_type\"",
        "fooocus_scheme"
    )

    private val generatorMarkers = listOf(
        "NovelAI",
        "Stable Diffusion",
        "Midjourney"
    )

    private val optOutPhrases = listOf(
        "do not use",
        "not for ai",
        "no ai",
        "prohibited",
        "forbidden",
        "anti-ai",
        "opt-out",
        "opt out"
    )

    private val stepsMarker = "Steps: "
    private val paramMarkers = listOf("Sampler: ", "CFG scale: ", "Seed: ")

    private class EncodedMarkers(
        val charset: java.nio.charset.Charset,
        val strict: List<ByteArray>,
        val steps: ByteArray,
        val params: List<ByteArray>,
        val generators: List<ByteArray>
    )

    private val encodedMarkers = listOf(Charsets.ISO_8859_1, Charsets.UTF_16BE, Charsets.UTF_16LE).map { charset ->
        EncodedMarkers(
            charset = charset,
            strict = strictMarkers.map { it.toByteArray(charset) },
            steps = stepsMarker.toByteArray(charset),
            params = paramMarkers.map { it.toByteArray(charset) },
            generators = generatorMarkers.map { it.toByteArray(charset) }
        )
    }

    fun isScannable(media: RemoteMedia): Boolean {
        if (media.isVideo || media.isGif) return false
        val clean = media.url.substringBefore('?').substringBefore('#').lowercase()
        return clean.startsWith("http") &&
            (clean.endsWith(".png") || clean.endsWith(".jpg") || clean.endsWith(".jpeg") || clean.endsWith(".webp"))
    }

    fun cachedVerdict(media: RemoteMedia): Boolean? = verdicts[media.url]

    suspend fun scan(items: List<RemoteMedia>, onDetected: suspend (RemoteMedia) -> Unit) = coroutineScope {
        items.filter { isScannable(it) }
            .map { media ->
                async {
                    val verdict = verdicts[media.url] ?: inspectDeduplicated(media.url)
                    if (verdict == true) onDetected(media)
                }
            }
            .awaitAll()
    }

    private suspend fun inspectDeduplicated(url: String): Boolean? {
        verdicts[url]?.let { return it }
        val existing = inFlight[url]
        if (existing != null) return existing.await()
        val deferred = CompletableDeferred<Boolean?>()
        val raced = inFlight.putIfAbsent(url, deferred)
        if (raced != null) return raced.await()
        try {
            val result = permits.withPermit {
                verdicts[url] ?: inspect(url)?.also { verdicts[url] = it }
            }
            deferred.complete(result)
            return result
        } catch (c: CancellationException) {
            deferred.complete(null)
            throw c
        } catch (_: Exception) {
            deferred.complete(null)
            return null
        } finally {
            inFlight.remove(url, deferred)
        }
    }

    private suspend fun fetchRange(url: String, rangeHeader: String): ByteArray? = coroutineScope {
        val referer = com.booru.app.core.network.BooruHeaders.refererFor(url)
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", BooruRepository.USER_AGENT)
            .apply { if (referer.isNotEmpty()) header("Referer", referer) }
            .header("Range", rangeHeader)
            .build()
        val call = client.newCall(request)
        val cancellation = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                call.cancel()
            }
        }
        try {
            call.await().use { response ->
                if (!response.isSuccessful) return@use null
                val contentType = response.header("Content-Type")?.lowercase() ?: ""
                if (contentType.isNotEmpty() && !contentType.startsWith("image/") && contentType != "application/octet-stream") {
                    return@use null
                }
                val source = response.body.source()
                source.request(HEADER_BYTES)
                val size = minOf(source.buffer.size, HEADER_BYTES)
                if (size <= 0L) return@use null
                source.buffer.readByteArray(size)
            }
        } finally {
            cancellation.cancel()
        }
    }

    private suspend fun inspect(url: String): Boolean? = withContext(Dispatchers.IO) {
        withTimeoutOrNull(TIMEOUT_MS) {
            try {
                val head = fetchRange(url, "bytes=0-${HEADER_BYTES - 1}") ?: return@withTimeoutOrNull null
                if (!hasImageMagic(head)) return@withTimeoutOrNull null
                if (containsAiTrace(head)) return@withTimeoutOrNull true
                if (isWebp(head)) {
                    val tail = fetchRange(url, "bytes=-$HEADER_BYTES")
                    if (tail != null && containsAiTrace(tail)) return@withTimeoutOrNull true
                }
                false
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                Log.d(TAG, "AI check skipped: ${e.javaClass.simpleName}")
                null
            }
        }
    }

    private fun isPng(bytes: ByteArray): Boolean =
        bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()

    private fun isWebp(bytes: ByteArray): Boolean =
        bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()

    private fun hasImageMagic(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val isJpeg = bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
        return isPng(bytes) || isJpeg || isWebp(bytes)
    }

    internal fun containsAiTrace(bytes: ByteArray): Boolean {
        if (scanDecodedBytes(bytes)) return true
        if (isPng(bytes) && scanPngCompressedChunks(bytes)) return true
        return false
    }

    private fun scanDecodedBytes(bytes: ByteArray): Boolean {
        for (encoded in encodedMarkers) {
            if (encoded.strict.any { indexOf(bytes, it) >= 0 }) return true
            if (indexOf(bytes, encoded.steps) >= 0 &&
                encoded.params.any { indexOf(bytes, it) >= 0 }
            ) return true
            for (marker in encoded.generators) {
                val pos = indexOf(bytes, marker)
                if (pos >= 0 && !isNearOptOut(bytes, pos, encoded.charset)) return true
            }
        }
        return false
    }

    private fun isNearOptOut(bytes: ByteArray, pos: Int, charset: java.nio.charset.Charset): Boolean {
        val windowRadius = if (charset == Charsets.ISO_8859_1) 128 else 256
        var start = (pos - windowRadius).coerceAtLeast(0)
        if (charset != Charsets.ISO_8859_1 && (pos - start) % 2 != 0 && start + 1 < bytes.size) {
            start++
        }
        var end = (pos + windowRadius).coerceAtMost(bytes.size)
        if (charset != Charsets.ISO_8859_1 && (end - start) % 2 != 0) {
            end--
        }
        if (end <= start) return false
        val snippet = String(bytes, start, end - start, charset).lowercase()
        return optOutPhrases.any { snippet.contains(it) }
    }

    private fun scanPngCompressedChunks(bytes: ByteArray): Boolean {
        var offset = 8
        while (offset + 12 <= bytes.size) {
            val length = ((bytes[offset].toInt() and 0xFF) shl 24) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
                (bytes[offset + 3].toInt() and 0xFF)
            if (length < 0 || offset + 12L + length > bytes.size) break
            val type = String(bytes, offset + 4, 4, Charsets.ISO_8859_1)
            val dataStart = offset + 8
            val dataEnd = dataStart + length
            if (type == "zTXt") {
                val nul = indexOfByte(bytes, 0, dataStart, dataEnd)
                if (nul > dataStart && nul + 2 < dataEnd && bytes[nul + 1] == 0.toByte()) {
                    val inflated = inflateBounded(bytes, nul + 2, dataEnd - (nul + 2))
                    if (inflated != null && scanDecodedBytes(inflated)) return true
                }
            } else if (type == "iTXt") {
                val nul1 = indexOfByte(bytes, 0, dataStart, dataEnd)
                if (nul1 > dataStart && nul1 + 3 < dataEnd && bytes[nul1 + 1] == 1.toByte() && bytes[nul1 + 2] == 0.toByte()) {
                    val nul2 = indexOfByte(bytes, 0, nul1 + 3, dataEnd)
                    val nul3 = if (nul2 >= 0) indexOfByte(bytes, 0, nul2 + 1, dataEnd) else -1
                    if (nul3 >= 0 && nul3 + 1 < dataEnd) {
                        val inflated = inflateBounded(bytes, nul3 + 1, dataEnd - (nul3 + 1))
                        if (inflated != null && scanDecodedBytes(inflated)) return true
                    }
                }
            }
            offset = dataEnd + 4
        }
        return false
    }

    private fun indexOfByte(bytes: ByteArray, target: Byte, start: Int, end: Int): Int {
        for (i in start until end) if (bytes[i] == target) return i
        return -1
    }

    private fun inflateBounded(src: ByteArray, offset: Int, length: Int): ByteArray? {
        val inflater = Inflater()
        return try {
            inflater.setInput(src, offset, length)
            val out = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            var total = 0
            while (!inflater.finished() && total < MAX_INFLATE_BYTES) {
                val n = inflater.inflate(buf)
                if (n <= 0) break
                val take = minOf(n, MAX_INFLATE_BYTES - total)
                out.write(buf, 0, take)
                total += take
            }
            out.toByteArray()
        } catch (_: Exception) {
            null
        } finally {
            inflater.end()
        }
    }

    private fun indexOf(haystack: ByteArray, needle: ByteArray): Int {
        if (needle.isEmpty() || haystack.size < needle.size) return -1
        val first = needle[0]
        val last = haystack.size - needle.size
        var i = 0
        while (i <= last) {
            if (haystack[i] == first) {
                var j = 1
                while (j < needle.size && haystack[i + j] == needle[j]) j++
                if (j == needle.size) return i
            }
            i++
        }
        return -1
    }
}
