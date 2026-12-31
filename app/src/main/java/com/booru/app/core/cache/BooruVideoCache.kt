package com.booru.app.core.cache

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.gif.AnimatedImageDecoder
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.CachePolicy
import coil3.request.crossfade
import coil3.video.VideoFrameDecoder
import com.booru.app.BooruApplication
import com.booru.app.core.network.BooruHeaders
import com.booru.app.core.network.MediaFallbackInterceptor
import com.booru.app.core.network.NetworkClient
import com.booru.app.core.network.await
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Path.Companion.toOkioPath
import okio.buffer
import okio.source

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
object BooruVideoCache {
    @Volatile
    private var simpleCache: androidx.media3.datasource.cache.SimpleCache? = null
    private val lock = Any()

    private const val USER_AGENT = BooruHeaders.BROWSER_USER_AGENT
    private const val FIRST_CHUNK_BYTES = 256L * 1024
    private const val TAIL_CHUNK_BYTES = 256L * 1024
    private const val CHUNK_BYTES = 512L * 1024
    private const val PREFETCH_WORKERS = 6
    private const val MAX_PREFETCH_BYTES = 200L * 1024 * 1024
    private const val HEAD_PREFETCH_BYTES = 2L * 1024 * 1024

    private val videoFallbackInterceptor = okhttp3.Interceptor { chain ->
        val req = chain.request()
        val resp = chain.proceed(req)
        if (resp.code != 404) return@Interceptor resp
        val raw = req.url.toString()
        if (!req.url.host.endsWith("realbooru.com", ignoreCase = true)) return@Interceptor resp
        val clean = raw.substringBefore("?").substringBefore("#")
        val suffix = raw.substring(clean.length)
        val alt = when {
            clean.endsWith(".mp4", ignoreCase = true) -> clean.dropLast(4) + ".webm" + suffix
            clean.endsWith(".webm", ignoreCase = true) -> clean.dropLast(5) + ".mp4" + suffix
            else -> return@Interceptor resp
        }
        resp.close()
        chain.proceed(req.newBuilder().url(alt).build())
    }

    private val writerExecutor: java.util.concurrent.ExecutorService =
        java.util.concurrent.Executors.newFixedThreadPool(PREFETCH_WORKERS) { runnable ->
            Thread(runnable, "booru-video-prefetch").apply { isDaemon = true }
        }
    @Volatile
    private var sharedDbProvider: androidx.media3.database.StandaloneDatabaseProvider? = null

    private val prefetchClient: OkHttpClient by lazy {
        NetworkClient.baseClient.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .addInterceptor(videoFallbackInterceptor)
            .build()
    }

    fun refererFor(url: String): String = BooruHeaders.refererFor(url)

    fun httpDataSourceFactory(url: String, client: OkHttpClient = playerClient): androidx.media3.datasource.okhttp.OkHttpDataSource.Factory {
        val referer = refererFor(url)
        val headers = if (referer.isNotEmpty()) {
            mapOf("Referer" to referer, "Accept" to "*/*")
        } else {
            mapOf("Accept" to "*/*")
        }
        return androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(client)
            .setUserAgent(USER_AGENT)
            .setDefaultRequestProperties(headers)
    }

    private val playerClient: OkHttpClient by lazy {
        NetworkClient.baseClient.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .addInterceptor(videoFallbackInterceptor)
            .build()
    }

    fun playerDataSourceFactory(
        context: android.content.Context,
        url: String,
        allowCacheWrite: Boolean = false
    ): androidx.media3.datasource.cache.CacheDataSource.Factory {
        val factory = androidx.media3.datasource.cache.CacheDataSource.Factory()
            .setCache(getCache(context))
            .setUpstreamDataSourceFactory(httpDataSourceFactory(url))
            .setFlags(androidx.media3.datasource.cache.CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        if (!allowCacheWrite || BooruApplication.isIncognito) {
            factory.setCacheWriteDataSinkFactory(null)
        }
        return factory
    }

    private suspend fun resolveContentLength(url: String): Long? = try {
        val referer = refererFor(url)
        val request = okhttp3.Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .apply { if (referer.isNotEmpty()) header("Referer", referer) }
            .header("Range", "bytes=0-0")
            .build()
        prefetchClient.newCall(request).await().use { response ->
            if (response.code != 206) null
            else response.header("Content-Range")?.substringAfter('/', "")?.trim()?.toLongOrNull()
        }
    } catch (c: kotlinx.coroutines.CancellationException) {
        throw c
    } catch (_: Exception) {
        null
    }

    private suspend fun runWriter(writer: androidx.media3.datasource.cache.CacheWriter) =
        kotlinx.coroutines.suspendCancellableCoroutine<Unit> { cont ->
            val future = writerExecutor.submit(Runnable {
                val result = runCatching { writer.cache() }
                if (cont.isActive) cont.resumeWith(result)
            })
            cont.invokeOnCancellation {
                writer.cancel()
                future.cancel(true)
            }
        }

    private suspend fun cacheChunk(
        cache: androidx.media3.datasource.cache.SimpleCache,
        upstream: androidx.media3.datasource.okhttp.OkHttpDataSource.Factory,
        url: String,
        start: Long,
        length: Long
    ): Boolean {
        if (cache.isCached(url, start, length)) return true
        val probe = cache.startReadWriteNonBlocking(url, start, length) ?: return false
        if (!probe.isCached) cache.releaseHoleSpan(probe)
        val dataSource = androidx.media3.datasource.cache.CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstream)
            .createDataSource()
        val spec = androidx.media3.datasource.DataSpec.Builder()
            .setUri(url)
            .setPosition(start)
            .setLength(length)
            .build()
        runWriter(androidx.media3.datasource.cache.CacheWriter(dataSource, spec, null, null))
        return true
    }

    suspend fun prefetchHead(context: android.content.Context, url: String) {
        prefetchInternal(context, url, maxBytes = HEAD_PREFETCH_BYTES, workers = 3)
    }

    suspend fun prefetchParallel(context: android.content.Context, url: String) {
        prefetchInternal(context, url, maxBytes = MAX_PREFETCH_BYTES, workers = PREFETCH_WORKERS)
    }

    private suspend fun prefetchInternal(
        context: android.content.Context,
        url: String,
        maxBytes: Long,
        workers: Int
    ) {
        if (BooruApplication.isIncognito) return
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            val cache = getCache(context)
            val length = resolveContentLength(url)
            if (length == null || length <= 0L || length > MAX_PREFETCH_BYTES) return@withContext
            val mutations = androidx.media3.datasource.cache.ContentMetadataMutations()
            androidx.media3.datasource.cache.ContentMetadataMutations.setContentLength(mutations, length)
            try {
                cache.applyContentMetadataMutations(url, mutations)
            } catch (_: Exception) {
            }
            val targetLimit = minOf(length, maxBytes)
            if (cache.isCached(url, 0L, targetLimit)) return@withContext

            val upstream = httpDataSourceFactory(url, prefetchClient)
            val chunks = java.util.concurrent.ConcurrentLinkedQueue<Pair<Long, Long>>()
            val firstLen = minOf(FIRST_CHUNK_BYTES, targetLimit)
            chunks.add(0L to firstLen)
            val tailStart = (length - TAIL_CHUNK_BYTES).coerceAtLeast(firstLen)
            val addTail = tailStart < length && tailStart >= firstLen
            if (addTail) {
                chunks.add(tailStart to (length - tailStart))
            }
            var position = firstLen
            val bodyEnd = if (addTail) minOf(targetLimit, tailStart) else targetLimit
            while (position < bodyEnd) {
                val len = minOf(CHUNK_BYTES, bodyEnd - position)
                chunks.add(position to len)
                position += len
            }
            var queue = chunks
            repeat(2) {
                if (queue.isEmpty()) return@repeat
                val current = queue
                val skipped = java.util.concurrent.ConcurrentLinkedQueue<Pair<Long, Long>>()
                kotlinx.coroutines.coroutineScope {
                    repeat(workers) {
                        launch {
                            var failures = 0
                            while (failures < 2) {
                                val (start, len) = current.poll() ?: break
                                val claimed = try {
                                    cacheChunk(cache, upstream, url, start, len)
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    failures++
                                    false
                                }
                                if (!claimed) skipped.add(start to len)
                            }
                        }
                    }
                }
                queue = skipped
            }
        }
    }

    private fun getDatabaseProvider(context: android.content.Context): androidx.media3.database.StandaloneDatabaseProvider {
        return sharedDbProvider ?: synchronized(lock) {
            sharedDbProvider ?: androidx.media3.database.StandaloneDatabaseProvider(context.applicationContext).also {
                sharedDbProvider = it
            }
        }
    }

    fun getCache(context: android.content.Context): androidx.media3.datasource.cache.SimpleCache {
        return simpleCache ?: synchronized(lock) {
            simpleCache ?: run {
                val cacheDir = java.io.File(context.applicationContext.cacheDir, "booru_video_cache")
                val databaseProvider = getDatabaseProvider(context)
                val evictor = androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor(512L * 1024 * 1024)
                androidx.media3.datasource.cache.SimpleCache(cacheDir, evictor, databaseProvider).also {
                    simpleCache = it
                }
            }
        }
    }

    fun deleteCacheDirectory(context: android.content.Context, dir: java.io.File) {
        synchronized(lock) {
            try {
                androidx.media3.datasource.cache.SimpleCache.delete(
                    dir,
                    getDatabaseProvider(context)
                )
            } catch (_: Exception) {}
            if (dir.exists()) dir.deleteRecursively()
        }
    }
}
