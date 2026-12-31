package com.booru.app.feature.offline

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.booru.app.core.booru.BooruRepository
import com.booru.app.core.model.RemoteMedia
import com.booru.app.core.network.BooruHeaders
import com.booru.app.core.network.MediaFallbackInterceptor
import com.booru.app.core.network.NetworkClient
import com.booru.app.core.network.await
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

object OfflineStore {
    private const val TAG = "OfflineStore"
    private const val DIR_NAME = "offline_media"
    private const val INDEX_NAME = "offline_index.json"
    private const val MAX_FILE_BYTES = 80L * 1024 * 1024
    private const val PARALLELISM = 4
    private val EXTENSION = Regex("[a-z0-9]{1,5}")
    private val HEX = "0123456789abcdef".toCharArray()
    private val MOTION_EXTENSIONS = setOf("mp4", "webm", "mkv", "mov", "gif")

    private val client by lazy {
        NetworkClient.baseClient.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.MINUTES)
            .addInterceptor(MediaFallbackInterceptor(allowThumbnail = false, allowSample = false))
            .build()
    }
    private val urlToFile = ConcurrentHashMap<String, String>()
    private val entryFiles = ConcurrentHashMap<String, Map<String, String>>()
    private val operationMutex = Mutex()
    private val activeCalls = ConcurrentHashMap.newKeySet<okhttp3.Call>()
    @Volatile private var dir: File? = null
    @Volatile private var indexFile: File? = null
    private val indexLoaded = kotlinx.coroutines.CompletableDeferred<Unit>()

    var posts by mutableStateOf<List<RemoteMedia>>(emptyList())
        private set
    var sizeBytes by mutableLongStateOf(0L)
        private set

    fun init(context: Context) {
        val base = context.applicationContext.filesDir
        dir = File(base, DIR_NAME).apply { mkdirs() }
        indexFile = File(base, INDEX_NAME)
    }

    suspend fun awaitLoaded() {
        indexLoaded.await()
    }

    suspend fun load() {
        try {
            operationMutex.withLock { loadIndex() }
        } finally {
            indexLoaded.complete(Unit)
        }
    }

    private suspend fun loadIndex() = withContext(Dispatchers.IO) {
        val file = indexFile ?: return@withContext
        val folder = dir ?: return@withContext
        if (!file.exists()) {
            folder.listFiles()?.forEach {
                try {
                    it.delete()
                } catch (_: Exception) {
                }
            }
            refreshSize()
            return@withContext
        }
        runCatching {
            val array = JSONObject(file.readText()).optJSONArray("posts") ?: JSONArray()
            val loaded = ArrayList<RemoteMedia>(array.length())
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val media = mediaFromJson(o)
                val files = o.optJSONObject("files")
                    ?.let { f -> f.keys().asSequence().associateWith { f.optString(it) } }
                    .orEmpty()
                    .filterValues { name -> name == File(name).name && isStoredFile(File(folder, name)) }
                if (listOf(media.url, media.sample).none { it.isNotBlank() && it in files }) continue
                entryFiles[media.mediaKey] = files
                files.forEach { (url, name) -> urlToFile[url] = name }
                loaded.add(media)
            }
            val referenced = urlToFile.values.toHashSet()
            folder.listFiles()?.forEach { candidate ->
                if (candidate.name !in referenced) {
                    try {
                        candidate.delete()
                    } catch (_: Exception) {
                    }
                }
            }
            withContext(Dispatchers.Main) { posts = loaded }
            refreshSize()
        }.onFailure {
            if (it is kotlinx.coroutines.CancellationException) throw it
            Log.w(TAG, "Failed to read offline index", it)
        }
    }

    fun fileForUrl(url: String): File? {
        if (url.isBlank()) return null
        val name = urlToFile[url] ?: return null
        val file = File(dir ?: return null, name)
        return file.takeIf(::isStoredFile)
    }

    fun exactFileForUrl(url: String): File? =
        fileForUrl(url)?.takeIf { it.name == storedFileName(url) }

    private fun isStoredFile(file: File): Boolean = file.isFile && file.length() > 0

    suspend fun clear() = withContext(Dispatchers.IO) {
        indexLoaded.await()
        operationMutex.withLock {
            urlToFile.clear()
            entryFiles.clear()
            withContext(Dispatchers.Main) { posts = emptyList() }
            try {
                indexFile?.let { file ->
                    Files.deleteIfExists(file.toPath())
                    Files.deleteIfExists(File(file.parentFile, "$INDEX_NAME.tmp").toPath())
                }
                dir?.listFiles()?.forEach { Files.deleteIfExists(it.toPath()) }
            } finally {
                refreshSize()
            }
        }
    }

    fun cancelActive() {
        activeCalls.forEach {
            try {
                it.cancel()
            } catch (_: Exception) {
            }
        }
    }

    fun contains(mediaKey: String): Boolean = entryFiles.containsKey(mediaKey)

    private fun hasStoredFile(mediaKey: String): Boolean = entryFiles[mediaKey]?.let { files ->
        val folder = dir ?: return@let false
        files.values.any { isStoredFile(File(folder, it)) }
    } == true

    suspend fun download(
        items: List<RemoteMedia>,
        preferOriginal: Boolean,
        onProgress: suspend (done: Int, bytes: Long) -> Unit
    ): Int {
        indexLoaded.await()
        return operationMutex.withLock { downloadLocked(items, preferOriginal, onProgress) }
    }

    private suspend fun downloadLocked(
        items: List<RemoteMedia>,
        preferOriginal: Boolean,
        onProgress: suspend (done: Int, bytes: Long) -> Unit
    ): Int = coroutineScope {
        val currentPosts = posts
        val previous = withContext(Dispatchers.IO) { currentPosts.filter { hasStoredFile(it.mediaKey) } }
        val known = previous.mapTo(HashSet()) { it.mediaKey }
        val knownUrls = previous.mapTo(HashSet()) { it.url }
        val fresh = items
            .filter { it.mediaKey !in known && (it.url.isBlank() || it.url !in knownUrls) }
            .distinctBy { it.mediaKey }
        val completedKeys = ConcurrentHashMap.newKeySet<String>()
        val bytes = AtomicLong(0L)
        val doneCount = AtomicInteger(0)
        val permits = Semaphore(PARALLELISM)
        fun snapshot() = fresh.filter { it.mediaKey in completedKeys } + previous
        val baseSize = sizeBytes
        val ticker = launch {
            var lastSaved = 0
            while (isActive) {
                val completed = completedKeys.size
                withContext(Dispatchers.Main) { sizeBytes = baseSize + bytes.get() }
                onProgress(doneCount.get(), bytes.get())
                if (completed - lastSaved >= 10) {
                    val saved = snapshot()
                    commit(saved)
                    lastSaved = saved.size - previous.size
                }
                delay(200)
            }
        }
        val workers = fresh.map { media ->
            async(Dispatchers.IO) {
                val ok = permits.withPermit { savePost(media, bytes, preferOriginal) }
                if (ok) completedKeys.add(media.mediaKey)
                doneCount.incrementAndGet()
            }
        }
        try {
            workers.awaitAll()
        } finally {
            ticker.cancel()
            cancelActive()
            withContext(NonCancellable) {
                workers.forEach { it.cancel() }
                workers.joinAll()
                ticker.join()
                try {
                    val result = snapshot()
                    commit(result)
                } finally {
                    val keys = posts.mapTo(HashSet()) { it.mediaKey }
                    entryFiles.keys.retainAll(keys)
                    withContext(Dispatchers.IO) {
                        val referenced = urlToFile.values.toHashSet()
                        dir?.listFiles()?.forEach { file -> if (file.name !in referenced) file.delete() }
                    }
                    refreshSize()
                }
                onProgress(doneCount.get(), bytes.get())
            }
        }
        completedKeys.size
    }

    private suspend fun commit(result: List<RemoteMedia>) {
        persist(result)
        val files = result.flatMap { entryFiles[it.mediaKey].orEmpty().entries }
        val urls = files.mapTo(HashSet()) { it.key }
        files.forEach { (url, name) -> urlToFile[url] = name }
        urlToFile.keys.retainAll(urls)
        withContext(Dispatchers.Main) { posts = result }
    }

    private suspend fun savePost(media: RemoteMedia, bytes: AtomicLong, preferOriginal: Boolean): Boolean {
        val folder = dir ?: return false
        val animated = media.isVideo || media.isGif
        val mainUrl = if (animated || preferOriginal) media.url.ifBlank { media.sample } else media.sample.ifBlank { media.url }
        if (mainUrl.isBlank()) return false
        val mainName = fetch(mainUrl, folder, bytes) ?: return false
        val files = HashMap<String, String>()
        files[mainUrl] = mainName
        if (media.url.isNotBlank()) files.putIfAbsent(media.url, mainName)
        val previewName = media.preview.takeIf { it.isNotBlank() && it != mainUrl }?.let { fetch(it, folder, bytes) }
        if (previewName != null) files[media.preview] = previewName
        if (media.sample.isNotBlank() && media.sample !in files) {
            val sampleExt = extensionOf(media.sample, "")
            val sampleIsMotion = sampleExt in MOTION_EXTENSIONS
            if (media.isVideo && !sampleIsMotion) {
                if (previewName != null) files[media.sample] = previewName
            } else {
                files[media.sample] = if (animated && !sampleIsMotion) previewName ?: mainName else mainName
            }
        }
        if (media.preview.isNotBlank() && media.preview !in files && !media.isVideo) {
            files[media.preview] = mainName
        }
        entryFiles[media.mediaKey] = files
        return true
    }

    private suspend fun fetch(url: String, folder: File, bytes: AtomicLong): String? {
        val name = storedFileName(url)
        val target = File(folder, name)
        if (target.exists() && target.length() > 0) return name
        val temp = try {
            File.createTempFile(name, ".tmp", folder)
        } catch (e: IOException) {
            Log.d(TAG, "Offline temp file failed: ${e.javaClass.simpleName}")
            return null
        }
        return try {
            val referer = BooruHeaders.refererFor(url)
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", BooruRepository.USER_AGENT)
                .apply { if (referer.isNotEmpty()) header("Referer", referer) }
                .build()
            val call = client.newCall(request)
            activeCalls.add(call)
            val ok = try {
                coroutineScope {
                    val cancellation = launch(start = CoroutineStart.UNDISPATCHED) {
                        try {
                            awaitCancellation()
                        } finally {
                            call.cancel()
                        }
                    }
                    try {
                        call.await().use { response ->
                            if (!response.isSuccessful) return@use false
                            val body = response.body
                            if (body.contentLength() > MAX_FILE_BYTES) return@use false
                            body.byteStream().use { input ->
                                temp.outputStream().use { out ->
                                    val buffer = ByteArray(16 * 1024)
                                    var total = 0L
                                    while (true) {
                                        val read = input.read(buffer)
                                        if (read == -1) break
                                        total += read
                                        if (total > MAX_FILE_BYTES) throw IOException("File too large")
                                        out.write(buffer, 0, read)
                                        bytes.addAndGet(read.toLong())
                                        kotlin.coroutines.coroutineContext.ensureActive()
                                    }
                                }
                            }
                            true
                        }
                    } finally {
                        cancellation.cancel()
                    }
                }
            } finally {
                activeCalls.remove(call)
            }
            if (!ok) return null
            when {
                temp.length() <= 0 -> { temp.delete(); null }
                target.exists() && target.length() > 0 -> { temp.delete(); name }
                temp.renameTo(target) -> name
                else -> { temp.delete(); null }
            }
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (e: Exception) {
            Log.d(TAG, "Offline fetch failed: ${e.javaClass.simpleName}")
            null
        } finally {
            temp.delete()
        }
    }

    private suspend fun persist(result: List<RemoteMedia>) = withContext(Dispatchers.IO) {
        val file = checkNotNull(indexFile)
        val array = JSONArray()
        for (media in result) {
            val files = entryFiles[media.mediaKey] ?: continue
            array.put(mediaToJson(media).put("files", JSONObject(files)))
        }
        val temp = File(file.parentFile, "$INDEX_NAME.tmp")
        try {
            temp.outputStream().use { output ->
                output.write(JSONObject().put("posts", array).toString().toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            try {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            temp.delete()
        }
    }

    private suspend fun refreshSize() {
        val total = withContext(Dispatchers.IO) { dir?.listFiles()?.sumOf { it.length() } ?: 0L }
        withContext(Dispatchers.Main) { sizeBytes = total }
    }

    private fun extensionOf(url: String, fallback: String): String {
        val ext = url.substringBefore('?').substringBefore('#').substringAfterLast('/').substringAfterLast('.', "").lowercase()
        return if (EXTENSION.matches(ext)) ext else fallback
    }

    private fun storedFileName(url: String): String = hash(url) + "." + extensionOf(url, "jpg")

    private fun hash(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        val out = CharArray(40)
        for (i in 0 until 20) {
            val v = digest[i].toInt() and 0xFF
            out[i * 2] = HEX[v ushr 4]
            out[i * 2 + 1] = HEX[v and 0x0F]
        }
        return String(out)
    }

    private fun mediaToJson(m: RemoteMedia) = JSONObject()
        .put("url", m.url).put("preview", m.preview).put("sample", m.sample).put("tags", m.tags)
        .put("score", m.score).put("source", m.source).put("rating", m.rating).put("id", m.id)
        .put("width", m.width).put("height", m.height).put("createdAt", m.createdAt).put("sourceId", m.sourceId)

    private fun mediaFromJson(o: JSONObject) = RemoteMedia(
        url = o.optString("url"),
        preview = o.optString("preview"),
        sample = o.optString("sample"),
        tags = o.optString("tags"),
        score = o.optInt("score"),
        source = o.optString("source"),
        rating = o.optString("rating", "u"),
        id = o.optString("id"),
        width = o.optInt("width"),
        height = o.optInt("height"),
        createdAt = o.optLong("createdAt"),
        sourceId = o.optString("sourceId")
    )
}
