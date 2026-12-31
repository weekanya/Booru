package com.booru.app.feature.update

import android.content.Context
import com.booru.app.core.network.NetworkClient
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

internal object ApkDownloader {
    private const val MAX_APK_BYTES = 100L * 1024L * 1024L

    suspend fun downloadAndVerify(
        context: Context,
        info: AppUpdateInfo,
        targetFile: File,
        tempFile: File,
        onProgress: suspend (progress: Float, text: String) -> Unit
    ) = coroutineScope {
        val downloadDir = targetFile.parentFile ?: throw IOException("Missing update directory")
        downloadDir.mkdirs()
        val canonicalDir = downloadDir.canonicalPath + File.separator
        if (!targetFile.canonicalPath.startsWith(canonicalDir) || !tempFile.canonicalPath.startsWith(canonicalDir)) {
            throw SecurityException("Invalid update file path")
        }
        if (targetFile.exists()) targetFile.delete()
        if (tempFile.exists()) tempFile.delete()

        val downloadUrl = info.apkDownloadUrl ?: throw IOException("Missing APK URL")
        if (!UpdateChecker.isTrustedApkUrl(downloadUrl)) {
            throw SecurityException("Untrusted download URL")
        }

        val client = NetworkClient.baseClient.newBuilder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(false)
            .addNetworkInterceptor { chain ->
                val reqUrl = chain.request().url
                if (!reqUrl.isHttps) {
                    throw IOException("Insecure HTTP redirect blocked: $reqUrl")
                }
                val redirectHost = reqUrl.host.lowercase()
                val allowedRedirect = redirectHost == "github.com" || redirectHost.endsWith(".github.com") ||
                    redirectHost == "objects.githubusercontent.com" || redirectHost.endsWith(".githubusercontent.com")
                if (!allowedRedirect) {
                    throw IOException("Redirect to untrusted host blocked: $redirectHost")
                }
                chain.proceed(chain.request())
            }
            .build()

        val request = Request.Builder()
            .url(downloadUrl)
            .header("User-Agent", "BooruApp/${info.latestVersion}")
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
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("HTTP error: ${response.code}")
                }

                val body = response.body
                val contentLength = body.contentLength()
                if (contentLength > MAX_APK_BYTES) {
                    throw SecurityException("Update package Content-Length $contentLength exceeds limit of $MAX_APK_BYTES bytes")
                }

                val buffer = ByteArray(8192)
                var bytesRead = 0
                var totalRead = 0L
                var lastUpdateMs = System.currentTimeMillis()

                tempFile.outputStream().use { out ->
                    body.byteStream().use { input ->
                        while (isActive && input.read(buffer).also { bytesRead = it } != -1) {
                            totalRead += bytesRead
                            if (totalRead > MAX_APK_BYTES) {
                                throw SecurityException("Update package exceeds maximum allowed size")
                            }
                            out.write(buffer, 0, bytesRead)
                            val now = System.currentTimeMillis()
                            if (contentLength > 0 && now - lastUpdateMs > 100) {
                                val progress = (totalRead.toFloat() / contentLength.toFloat()).coerceIn(0f, 1f)
                                val readMb = String.format(Locale.US, "%.1f", totalRead / (1024f * 1024f))
                                val totalMb = String.format(Locale.US, "%.1f", contentLength / (1024f * 1024f))
                                onProgress(progress, "${(progress * 100).toInt()}% ($readMb MB / $totalMb MB)")
                                lastUpdateMs = now
                            }
                        }
                    }
                }

                ensureActive()

                if (!tempFile.exists() || tempFile.length() == 0L) {
                    throw IOException("Downloaded APK file is empty")
                }

                if (!ApkInstaller.verifyApkSignature(context, tempFile)) {
                    throw SecurityException("APK signature verification failed")
                }

                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    throw IOException("Failed to rename temporary APK to target file")
                }
            }
        } finally {
            cancellation.cancel()
        }
    }
}
