package com.booru.app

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
import com.booru.app.core.cache.BooruCacheManager
import com.booru.app.core.network.BooruHeaders
import com.booru.app.core.network.MediaFallbackInterceptor
import com.booru.app.core.network.NetworkClient
import com.booru.app.core.network.await
import com.booru.app.core.tags.TagCategoryCache
import com.booru.app.feature.offline.OfflineStore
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

internal fun Context.appVersionName(): String? = runCatching {
    val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        packageManager.getPackageInfo(packageName, 0)
    }
    info.versionName
}.getOrNull()

class BooruApplication : Application(), SingletonImageLoader.Factory {

    companion object {
        @Volatile
        var isIncognito: Boolean = false
    }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        com.booru.app.core.tags.TagCategoryCache.init(this)
        com.booru.app.feature.offline.OfflineStore.init(this)
        appScope.launch { com.booru.app.feature.offline.OfflineStore.load() }
        appScope.launch { com.booru.app.core.tags.TagCategoryCache.ensureLoaded() }
        val clearOnLaunch = BooruCacheManager.isClearOnLaunchEnabled(this)
        val trash = if (clearOnLaunch) {
            BooruCacheManager.moveBrowsingCacheToTrash(this)
        } else {
            BooruCacheManager.leftoverTrash(this)
        }
        appScope.launch {
            BooruCacheManager.deleteTrash(this@BooruApplication, trash, clearExternal = clearOnLaunch)
            val currentVersion = appVersionName()
            if (currentVersion != null) BooruCacheManager.pruneStaleUpdates(this@BooruApplication, currentVersion)
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val okHttpClient = NetworkClient.baseClient.newBuilder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val originalRequest = chain.request()
                val url = originalRequest.url.toString()

                val favFile = BooruCacheManager.getFavoriteFileForUrl(this, url)
                    ?: com.booru.app.feature.offline.OfflineStore.fileForUrl(url)
                if (favFile != null && favFile.exists() && favFile.length() > 0) {
                    val responseBody = runCatching {
                        val mediaType = (favFile.name.substringAfterLast(".").let { ext ->
                            when (ext.lowercase()) {
                                "png" -> "image/png"
                                "gif" -> "image/gif"
                                "webp" -> "image/webp"
                                "mp4" -> "video/mp4"
                                "webm" -> "video/webm"
                                "mkv" -> "video/x-matroska"
                                "mov" -> "video/quicktime"
                                else -> "image/jpeg"
                            }
                        }).toMediaType()
                        favFile.source().buffer().asResponseBody(mediaType, favFile.length())
                    }.getOrNull()
                    if (responseBody != null) {
                        return@addInterceptor Response.Builder()
                            .request(originalRequest)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK (Served from favorites storage)")
                            .body(responseBody)
                            .build()
                    }
                }

                val referer = BooruHeaders.refererFor(url)
                val userAgent = BooruHeaders.BROWSER_USER_AGENT

                val reqBuilder = originalRequest.newBuilder()
                    .header("User-Agent", userAgent)
                    .header("Accept", "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8")
                if (referer.isNotEmpty()) {
                    reqBuilder.header("Referer", referer)
                } else {
                    reqBuilder.removeHeader("Referer")
                }

                chain.proceed(reqBuilder.build())
            }
            .addInterceptor(MediaFallbackInterceptor(allowThumbnail = true))
            .build()

        return ImageLoader.Builder(this)
            .components {
                add(coil3.intercept.Interceptor { chain ->
                    val req = if (isIncognito) {
                        chain.request.newBuilder().diskCachePolicy(CachePolicy.READ_ONLY).build()
                    } else {
                        chain.request
                    }
                    chain.withRequest(req).proceed()
                })
                add(OkHttpNetworkFetcherFactory(callFactory = { okHttpClient }))
                add(AnimatedImageDecoder.Factory())
                add(VideoFrameDecoder.Factory())
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(this, 0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache").toOkioPath())
                    .maxSizeBytes(200L * 1024 * 1024)
                    .build()
            }
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .crossfade(true)
            .build()
    }
}

