package com.booru.app

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.booru.app.data.AppLanguage
import com.booru.app.data.AppUpdateInfo
import com.booru.app.data.BooruCacheManager
import com.booru.app.data.BooruPreferences
import com.booru.app.data.CustomBooruSource
import com.booru.app.data.ImageQuality
import com.booru.app.data.TagCategory
import com.booru.app.data.TagClassifier
import com.booru.app.data.UpdateChecker
import com.booru.app.data.db.AppDatabase
import com.booru.app.data.db.FavoriteEntity
import com.booru.app.data.isBuiltInSourceName
import com.booru.app.data.isHttpsBooruUrl
import com.booru.app.data.sanitizeBooruBaseUrl
import com.booru.app.data.security.SecureCredentialsStorage
import com.booru.app.ui.AppPalette
import com.booru.app.ui.ThemeMode
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import com.booru.app.data.network.NetworkClient
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

enum class ContentType { PHOTOS, VIDEOS, GIFS }

class GalleryViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = BooruRepository()
    val prefs = BooruPreferences(application)
    private val appearancePrefs = application.getSharedPreferences(APPEARANCE_PREFS, Context.MODE_PRIVATE)
    private val secureStorage = SecureCredentialsStorage(application)
    private val favoriteDao = AppDatabase.getDatabase(application).favoriteDao()
    private val historyDao = AppDatabase.getDatabase(application).historyDao()
    private val viewedForHistory = HashSet<String>()
    private var lastRecordedSearch: Pair<String, Long>? = null

    var updateInfo by mutableStateOf<AppUpdateInfo?>(null); private set
    var isCheckingUpdate by mutableStateOf(false); private set
    var manualCheckResult by mutableStateOf<String?>(null); private set
    var isDownloadingUpdate by mutableStateOf(false); private set
    var updateDownloadProgress by mutableFloatStateOf(0f); private set
    var updateDownloadProgressText by mutableStateOf(""); private set
    var updateDownloadError by mutableStateOf<String?>(null); private set
    var downloadedApkFile by mutableStateOf<File?>(null); private set


    var results by mutableStateOf<List<RemoteMedia>>(emptyList()); private set
    var loading by mutableStateOf(true); private set
    var isRefreshing by mutableStateOf(false); private set
    var isPullRefreshing by mutableStateOf(false); private set
    var isTabRefreshing by mutableStateOf(false); private set
    var loadingMore by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var isAuthError by mutableStateOf(false); private set
    var authErrorSource by mutableStateOf<String?>(null); private set
    var authErrorCode by mutableStateOf<Int?>(null); private set

    var query by mutableStateOf(""); private set
    var source by mutableStateOf(BooruRepository.SOURCE_ALL); private set
    var safeMode by mutableStateOf(false); private set
    var excludeSafe by mutableStateOf(false); private set
    var noAi by mutableStateOf(false); private set
    var noFurry by mutableStateOf(false); private set
    var dataSaverOnMobile by mutableStateOf(false); private set
    var isMeteredNetwork by mutableStateOf(
        runCatching { application.getSystemService(android.net.ConnectivityManager::class.java)?.isActiveNetworkMetered == true }.getOrDefault(false)
    ); private set

    val isDataSaverActive: Boolean get() = dataSaverOnMobile && isMeteredNetwork

    val ratingFilterApplies: Boolean get() = source != BooruRepository.SOURCE_REALBOORU

    val effectiveImageQuality: ImageQuality get() = if (isDataSaverActive) ImageQuality.SAVER else imageQuality

    private val connectivity = application.getSystemService(android.net.ConnectivityManager::class.java)
    private val networkCallback = object : android.net.ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: android.net.Network, caps: android.net.NetworkCapabilities) {
            val metered = !caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            viewModelScope.launch { isMeteredNetwork = metered }
        }

        override fun onLost(network: android.net.Network) {
            val metered = runCatching { connectivity?.isActiveNetworkMetered == true }.getOrDefault(false)
            viewModelScope.launch { isMeteredNetwork = metered }
        }
    }
    var sortOrder by mutableStateOf(SortOrder.NEWEST); private set
    var minScore by mutableIntStateOf(0); private set

    var themeMode by mutableStateOf(
        appearancePrefs.getString(KEY_THEME, null)?.let { code -> ThemeMode.entries.find { it.code == code } } ?: ThemeMode.SYSTEM
    ); private set
    var palette by mutableStateOf(
        appearancePrefs.getString(KEY_PALETTE, null)?.let { code -> AppPalette.entries.find { it.code == code } } ?: AppPalette.MONET
    ); private set
    var language by mutableStateOf(
        appearancePrefs.getString(KEY_LANGUAGE, null)?.let { code -> AppLanguage.entries.find { it.code == code } } ?: AppLanguage.ENGLISH
    ); private set

    private fun rememberAppearance() {
        appearancePrefs.edit {
            putString(KEY_THEME, themeMode.code)
            putString(KEY_PALETTE, palette.code)
            putString(KEY_LANGUAGE, language.code)
        }
        applySystemNightMode(themeMode)
    }

    private fun applySystemNightMode(mode: ThemeMode) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val uiModeManager = getApplication<Application>().getSystemService(android.app.UiModeManager::class.java) ?: return
        val target = when (mode) {
            ThemeMode.DARK -> android.app.UiModeManager.MODE_NIGHT_YES
            ThemeMode.LIGHT -> android.app.UiModeManager.MODE_NIGHT_NO
            ThemeMode.SYSTEM -> android.app.UiModeManager.MODE_NIGHT_AUTO
        }
        if (appearancePrefs.getInt(KEY_APPLIED_NIGHT_MODE, -1) == target) return
        runCatching { uiModeManager.setApplicationNightMode(target) }
            .onSuccess { appearancePrefs.edit { putInt(KEY_APPLIED_NIGHT_MODE, target) } }
    }

    var rule34UserId by mutableStateOf(""); private set
    var rule34ApiKey by mutableStateOf(""); private set
    var gelbooruUserId by mutableStateOf(""); private set
    var gelbooruApiKey by mutableStateOf(""); private set

    var favoritesList by mutableStateOf<List<RemoteMedia>>(emptyList()); private set
    var favoriteKeys by mutableStateOf<Set<String>>(emptySet()); private set

    var searchHistory by mutableStateOf<List<String>>(emptyList()); private set
    var tagSuggestions by mutableStateOf<List<TagSuggestion>>(emptyList()); private set
    var tagBlacklist by mutableStateOf<List<String>>(emptyList()); private set

    var imageQuality by mutableStateOf(ImageQuality.SAMPLE); private set
    var customSources by mutableStateOf<List<CustomBooruSource>>(emptyList()); private set
    var selectedContentTypes by mutableStateOf<Set<ContentType>>(emptySet()); private set
    var recommendationTags by mutableStateOf<List<String>>(emptyList()); private set
    var recommendationScores by mutableStateOf<List<Pair<String, Float>>>(emptyList()); private set
    @Volatile private var recordedRecTagsMap: Map<String, Float> = emptyMap()
    private val viewedForRecommendations = HashSet<String>()
    private val notInterestedKeys = HashSet<String>()
    private val recentRecShown = LinkedHashSet<String>()
    private var lastFeedLoadedAt = 0L
    var scrollToTopTrigger by mutableLongStateOf(0L); private set
    var refreshSeed by mutableIntStateOf(0); private set
    var isIncognito by mutableStateOf(false); private set
    private var incognitoLoaded = false
    private val suppressRecording: Boolean get() = isIncognito || !incognitoLoaded
    var recommendationRatio by mutableFloatStateOf(0.5f); private set
    var biometricLockEnabled by mutableStateOf(false); private set
    var lockStateLoaded by mutableStateOf(false); private set
    var biometricLockTimeoutMin by mutableIntStateOf(0); private set
    var favoriteFolders by mutableStateOf<Map<String, String>>(emptyMap()); private set
    var customFolders by mutableStateOf<Set<String>>(emptySet()); private set
    var gridColumnsCount by mutableIntStateOf(0); private set
    var realbooruScores by mutableStateOf<Map<String, Int>>(emptyMap()); private set
    private val realbooruScoreInFlight = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val realbooruScoreSemaphore = kotlinx.coroutines.sync.Semaphore(4)

    private var currentPage = 0
    private var committedPage = 0
    private var committedHasMore = true
    private val committedRecTagPages = HashMap<String, Int>()
    var hasMore by mutableStateOf(true); private set
    var activeTagCount by mutableIntStateOf(0); private set
    private var searchJob: Job? = null
    private var loadMoreJob: Job? = null
    private var suggestionJob: Job? = null
    private var tagCountJob: Job? = null
    private var currentSearchGeneration = 0L
    private var loadMoreToken = 0L
    private var emptyLoadMoreStreak = 0
    var loadMoreError by mutableStateOf(false); private set
    var isNetworkError by mutableStateOf(false); private set
    var isTimeoutError by mutableStateOf(false); private set
    var isBlockedError by mutableStateOf(false); private set
    var isUnreachableError by mutableStateOf(false); private set
    var resultsEpoch by mutableIntStateOf(0); private set
    private val favoriteMutex = Mutex()

    init {
        try {
            connectivity?.registerDefaultNetworkCallback(networkCallback)
        } catch (_: Exception) {
        }
    }

    private suspend fun <T> readPref(flow: Flow<T>, fallback: T): T = try {
        flow.first()
    } catch (c: CancellationException) {
        throw c
    } catch (e: Exception) {
        Log.w(TAG, "Failed to read preference: ${e.message}", e)
        fallback
    }

    init {
        viewModelScope.launch {
            themeMode = readPref(prefs.themeMode, themeMode)
            palette = readPref(prefs.palette, palette)
            language = readPref(prefs.language, language)
            rememberAppearance()
            val persistedIncognito = readPref(prefs.incognitoFlow, false)
            if (!incognitoLoaded) {
                isIncognito = persistedIncognito
                BooruApplication.isIncognito = persistedIncognito
                incognitoLoaded = true
            }
            biometricLockEnabled = readPref(prefs.biometricLockEnabled, false)
            biometricLockTimeoutMin = readPref(prefs.biometricLockTimeoutMin, 0)
            lockStateLoaded = true
            val secureAvailable = withContext(Dispatchers.IO) { secureStorage.isSecureStorageAvailable }
            try {
                if (secureAvailable) {
                    prefs.migrateLegacyCredentialsAndCustomSources(secureStorage)
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                Log.w(TAG, "Credential migration failed: ${e.message}", e)
            }
            val storedKeys = withContext(Dispatchers.IO) {
                listOf(
                    secureStorage.getRule34UserId(),
                    secureStorage.getRule34ApiKey(),
                    secureStorage.getGelbooruUserId(),
                    secureStorage.getGelbooruApiKey()
                )
            }
            rule34UserId = storedKeys[0]
            rule34ApiKey = storedKeys[1]
            gelbooruUserId = storedKeys[2]
            gelbooruApiKey = storedKeys[3]
            cachedCredentials = null

            try {
                val legacyFavs = prefs.favorites.first()
                if (legacyFavs.isNotEmpty()) {
                    legacyFavs.forEach { fav ->
                        favoriteDao.insert(FavoriteEntity.fromRemoteMedia(fav))
                    }
                    prefs.clearLegacyFavorites()
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                Log.w(TAG, "Legacy favorites migration failed: ${e.message}", e)
            }

            val initialSafe = readPref(prefs.safeMode, false)
            val initialExcludeSafe = readPref(prefs.excludeSafe, false)
            val initialNoAi = readPref(prefs.noAiFilter, false)
            val initialCustom = readPref(prefs.customSources, emptyList())
            val initialBlacklist = readPref(prefs.tagBlacklist, emptyList())
            val initialRecMap = readPref(prefs.recommendationTags, emptyMap())
            recordedRecTagsMap = initialRecMap
            val initialFavorites = try {
                withContext(Dispatchers.IO) { favoriteDao.getAllFavoritesList().map { it.toRemoteMedia() } }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                Log.w(TAG, "Failed to load favorites: ${e.message}", e)
                null
            }
            if (initialFavorites != null) {
                favoritesList = initialFavorites
                favoriteKeys = initialFavorites.mapTo(HashSet()) { it.mediaKey }
            }
            val loadedCustomCreds = withContext(Dispatchers.IO) {
                val map = HashMap<String, Pair<String, String>>()
                if (secureStorage.isSecureStorageAvailable) {
                    initialCustom.forEach {
                        val apiKey = secureStorage.getCustomApiKey(it.id)
                        val userId = secureStorage.getCustomUserId(it.id)
                        if (apiKey.isNotBlank() || userId.isNotBlank()) {
                            map[it.id] = apiKey to userId
                        }
                    }
                }
                map
            }
            customCredentialsCache.clear()
            customCredentialsCache.putAll(loadedCustomCreds)
            customSources = initialCustom
            cachedCredentials = null
            safeMode = initialSafe
            excludeSafe = initialExcludeSafe
            noAi = initialNoAi
            noFurry = readPref(prefs.noFurryFilter, false)
            dataSaverOnMobile = readPref(prefs.dataSaverOnMobile, false)
            repo.excludeFurry = noFurry
            sortOrder = readPref(prefs.sortOrder, SortOrder.NEWEST)
            minScore = readPref(prefs.minScore, 0)
            selectedContentTypes = readPref(prefs.contentTypes, emptySet())
            tagBlacklist = initialBlacklist
            val initialRecScores = withContext(Dispatchers.Default) {
                computeRecommendationScores(favoritesList, tagBlacklist, recordedRecTagsMap)
            }
            recommendationScores = initialRecScores
            recommendationTags = initialRecScores.map { it.first }
            recommendationRatio = readPref(prefs.recommendationRatio, 0.5f)
            biometricLockEnabled = readPref(prefs.biometricLockEnabled, biometricLockEnabled)
            biometricLockTimeoutMin = readPref(prefs.biometricLockTimeoutMin, biometricLockTimeoutMin)
            favoriteFolders = readPref(prefs.favoriteFolders, emptyMap())
            val legacyYandeFolders = favoriteFolders.filterKeys { it.startsWith("yande.re_") }
            if (legacyYandeFolders.isNotEmpty()) {
                try {
                    for ((legacyKey, folder) in legacyYandeFolders) {
                        prefs.setMediaFolder(legacyKey, null)
                        prefs.setMediaFolder("yande_" + legacyKey.removePrefix("yande.re_"), folder)
                    }
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    Log.w(TAG, "Folder migration failed: ${e.message}", e)
                }
                favoriteFolders = readPref(prefs.favoriteFolders, favoriteFolders)
            }
            customFolders = readPref(prefs.customFolders, emptySet())
            gridColumnsCount = readPref(prefs.gridColumnsCount, 0)
            imageQuality = readPref(prefs.imageQuality, ImageQuality.SAMPLE)
            offlineCount = readPref(prefs.offlineCount, 200)
            disabledSources = readPref(prefs.disabledSources, emptySet())
            notInterestedKeys.addAll(readPref(prefs.notInterestedKeys, emptyList()))
            recentRecShown.addAll(readPref(prefs.recentRecShownKeys, emptyList()))

            search(source, "", safeMode)

            startLongLivedObservers()
            pruneHistory()

            if (initialFavorites != null) {
                launch(Dispatchers.IO) {
                    try {
                        BooruCacheManager.pruneOrphanedFavoritesMedia(getApplication(), initialFavorites, keepNewerThanMs = FAVORITE_PRUNE_GRACE_MS)
                    } catch (c: CancellationException) {
                        throw c
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    private fun startLongLivedObservers() {
        viewModelScope.launch {
            prefs.themeMode.collect {
                themeMode = it
                rememberAppearance()
            }
        }
        viewModelScope.launch {
            prefs.palette.collect {
                palette = it
                rememberAppearance()
            }
        }
        viewModelScope.launch {
            prefs.language.collect {
                language = it
                rememberAppearance()
            }
        }
        viewModelScope.launch {
            prefs.safeMode.collect { safeMode = it }
        }
        viewModelScope.launch {
            prefs.excludeSafe.collect { excludeSafe = it }
        }
        viewModelScope.launch {
            prefs.noAiFilter.collect { noAi = it }
        }
        viewModelScope.launch {
            prefs.dataSaverOnMobile.collect { dataSaverOnMobile = it }
        }
        viewModelScope.launch {
            prefs.searchHistory.collect { searchHistory = it }
        }
        viewModelScope.launch {
            prefs.recommendationTags.collect { map ->
                recordedRecTagsMap = map
                recalculateRecommendationTags()
            }
        }
        viewModelScope.launch {
            prefs.imageQuality.collect { imageQuality = it }
        }
        viewModelScope.launch {
            prefs.customSources.collect { sources ->
                if (sources != customSources) {
                    customSources = sources
                    cachedCredentials = null
                }
            }
        }
        viewModelScope.launch {
            prefs.tagBlacklist.collect { bl ->
                if (bl == tagBlacklist) return@collect
                tagBlacklist = bl
                if (results.isNotEmpty()) {
                    val current = results
                    val filtered = withContext(Dispatchers.Default) {
                        current.filterNot { com.booru.app.data.TagBlacklistMatcher.isBlacklisted(it, bl) }
                    }
                    if (results === current) results = filtered
                }
                recalculateRecommendationTags()
            }
        }
        viewModelScope.launch {
            favoriteDao.getAllFavorites()
                .map { entities -> entities.map { it.toRemoteMedia() } }
                .flowOn(Dispatchers.Default)
                .collect { mediaList ->
                    updateFavoritesState(mediaList)
                }
        }
        viewModelScope.launch {
            prefs.recommendationRatio.collect { recommendationRatio = it }
        }
        viewModelScope.launch {
            prefs.biometricLockEnabled.collect { biometricLockEnabled = it }
        }
        viewModelScope.launch {
            prefs.biometricLockTimeoutMin.collect { biometricLockTimeoutMin = it }
        }
        viewModelScope.launch {
            prefs.favoriteFolders.collect { favoriteFolders = it }
        }
        viewModelScope.launch {
            prefs.customFolders.collect { customFolders = it }
        }
        viewModelScope.launch {
            prefs.gridColumnsCount.collect { gridColumnsCount = it }
        }
        viewModelScope.launch {
            checkForUpdates(isAutoCheck = true)
        }
    }

    private var updateCheckJob: Job? = null

    fun checkForUpdates(isAutoCheck: Boolean = false) {
        if (updateCheckJob?.isActive == true && isAutoCheck) return
        updateCheckJob?.cancel()
        updateCheckJob = viewModelScope.launch {
            val ownJob = coroutineContext[Job]
            isCheckingUpdate = true
            manualCheckResult = null
            try {
                val currentVer = getApplication<Application>().appVersionName() ?: "7.0"

                val release = UpdateChecker.fetchLatestRelease()
                if (release == null) {
                    if (!isAutoCheck) {
                        manualCheckResult = "ERROR"
                    }
                } else if (UpdateChecker.isNewerVersion(release.latestVersion, currentVer)) {
                    if (!isDownloadingUpdate) {
                        if (isAutoCheck) {
                            val ignoredVersion = prefs.ignoredUpdateVersion.first()
                            if (ignoredVersion != release.latestVersion) {
                                updateInfo = release
                            }
                        } else {
                            updateInfo = release
                        }
                    }
                } else {
                    if (!isAutoCheck) {
                        manualCheckResult = "UP_TO_DATE"
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                Log.w(TAG, "Update check failed: ${e.message}", e)
                if (!isAutoCheck) {
                    manualCheckResult = "ERROR"
                }
            } finally {
                if (updateCheckJob === ownJob) {
                    isCheckingUpdate = false
                }
            }
        }
    }

    private var updateDownloadJob: Job? = null
    private var deleteApkJob: Job? = null

    fun cancelUpdateDownload() {
        updateDownloadJob?.cancel()
        isDownloadingUpdate = false
        updateDownloadProgress = 0f
        updateDownloadProgressText = "0%"
    }

    fun downloadUpdate(context: Context, info: AppUpdateInfo) {
        if (isDownloadingUpdate) return
        if (info.apkDownloadUrl.isNullOrBlank()) {
            updateDownloadError = com.booru.app.data.Strings.tr(language, "No APK file found in this release", "В этом релизе нет APK-файла", "このリリースに APK ファイルがありません", "此版本中没有 APK 文件", "이 릴리스에 APK 파일이 없습니다", "لا يوجد ملف APK في هذا الإصدار")
            return
        }
        val context: Context = context.applicationContext

        isDownloadingUpdate = true
        updateDownloadProgress = 0f
        updateDownloadProgressText = "0%"
        updateDownloadError = null

        val downloadDir = File(context.cacheDir, "updates")
        val safeVersion = com.booru.app.data.UpdateChecker.sanitizeVersionFileName(info.latestVersion)
        val targetFile = File(downloadDir, "booru_$safeVersion.apk")
        val tempFile = File(downloadDir, "booru_$safeVersion.apk.tmp")

        val previousJob = updateDownloadJob
        val pendingDelete = deleteApkJob
        updateDownloadJob = viewModelScope.launch(Dispatchers.IO) {
            previousJob?.cancelAndJoin()
            pendingDelete?.join()
            val ownJob = coroutineContext[Job]
            try {
                downloadDir.mkdirs()
                val canonicalDir = downloadDir.canonicalPath + File.separator
                if (!targetFile.canonicalPath.startsWith(canonicalDir) || !tempFile.canonicalPath.startsWith(canonicalDir)) {
                    throw SecurityException("Invalid update file path")
                }
                if (targetFile.exists()) {
                    targetFile.delete()
                }
                if (tempFile.exists()) {
                    tempFile.delete()
                }

                val downloadUrl = info.apkDownloadUrl
                if (!com.booru.app.data.UpdateChecker.isTrustedApkUrl(downloadUrl)) {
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
                        val maxAllowedBytes = 100L * 1024L * 1024L
                        if (contentLength > maxAllowedBytes) {
                            throw SecurityException("Update package Content-Length $contentLength exceeds limit of $maxAllowedBytes bytes")
                        }

                        val inputStream = body.byteStream()
                        val outputStream = tempFile.outputStream()

                        val buffer = ByteArray(8192)
                        var bytesRead = 0
                        var totalRead = 0L
                        var lastUpdateMs = System.currentTimeMillis()

                        outputStream.use { out ->
                            inputStream.use { input ->
                                while (isActive && input.read(buffer).also { bytesRead = it } != -1) {
                                    totalRead += bytesRead
                                    if (totalRead > maxAllowedBytes) {
                                        throw SecurityException("Update package exceeds maximum allowed size")
                                    }
                                    out.write(buffer, 0, bytesRead)
                                    val now = System.currentTimeMillis()
                                    if (contentLength > 0 && now - lastUpdateMs > 100) {
                                        val progress = (totalRead.toFloat() / contentLength.toFloat()).coerceIn(0f, 1f)
                                        val readMb = String.format(java.util.Locale.US, "%.1f", totalRead / (1024f * 1024f))
                                        val totalMb = String.format(java.util.Locale.US, "%.1f", contentLength / (1024f * 1024f))
                                        withContext(Dispatchers.Main) {
                                            updateDownloadProgress = progress
                                            updateDownloadProgressText = "${(progress * 100).toInt()}% ($readMb MB / $totalMb MB)"
                                        }
                                        lastUpdateMs = now
                                    }
                                }
                            }
                        }

                        ensureActive()

                        if (!tempFile.exists() || tempFile.length() == 0L) {
                            throw IOException("Downloaded APK file is empty")
                        }

                        if (!verifyApkSignature(context, tempFile)) {
                            throw SecurityException("APK signature verification failed")
                        }

                        if (targetFile.exists()) targetFile.delete()
                        if (!tempFile.renameTo(targetFile)) {
                            throw IOException("Failed to rename temporary APK to target file")
                        }

                        withContext(Dispatchers.Main) {
                            updateDownloadProgress = 1f
                            updateDownloadProgressText = "100%"
                            downloadedApkFile = targetFile
                            isDownloadingUpdate = false
                            installApk(context, targetFile)
                        }
                    }
                } finally {
                    cancellation.cancel()
                }
            } catch (c: CancellationException) {
                if (tempFile.exists()) tempFile.delete()
                if (targetFile.exists()) targetFile.delete()
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main) {
                    if (updateDownloadJob === ownJob) isDownloadingUpdate = false
                }
                throw c
            } catch (e: Exception) {
                if (tempFile.exists()) tempFile.delete()
                if (targetFile.exists()) targetFile.delete()
                withContext(Dispatchers.Main) {
                    if (updateDownloadJob === ownJob) {
                        isDownloadingUpdate = false
                        updateDownloadError = if (e is java.io.InterruptedIOException) {
                            com.booru.app.data.Strings.tr(language, "Download timed out", "Время загрузки истекло", "ダウンロードがタイムアウトしました", "下载超时", "다운로드 시간이 초과되었습니다", "انتهت مهلة التنزيل")
                        } else {
                            e.message ?: com.booru.app.data.Strings.downloadFailed(language)
                        }
                    }
                }
            } finally {
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main) {
                    if (updateDownloadJob === ownJob) isDownloadingUpdate = false
                }
            }
        }
    }

    private var isInstallingApk = false

    fun installApk(context: Context, file: File) {
        if (isInstallingApk) return
        isInstallingApk = true
        val context: Context = context.applicationContext
        viewModelScope.launch {
            try {
                if (!withContext(Dispatchers.IO) { file.exists() }) {
                    if (downloadedApkFile == file) downloadedApkFile = null
                    updateDownloadError = com.booru.app.data.Strings.tr(language, "Downloaded APK is missing", "Скачанный APK не найден", "ダウンロードした APK が見つかりません", "找不到已下载的 APK", "다운로드한 APK를 찾을 수 없습니다", "ملف APK الذي تم تنزيله مفقود")
                    return@launch
                }
                val verified = withContext(Dispatchers.IO) { verifyApkSignature(context, file) }
                if (!verified) {
                    withContext(Dispatchers.IO) { if (file.exists()) file.delete() }
                    if (downloadedApkFile == file) downloadedApkFile = null
                    updateDownloadError = com.booru.app.data.Strings.tr(language, "APK signature verification failed", "Подпись APK не прошла проверку", "APK の署名を検証できませんでした", "APK 签名验证失败", "APK 서명 확인에 실패했습니다", "فشل التحقق من توقيع APK")
                    return@launch
                }
                launchApkInstaller(context, file)
            } finally {
                isInstallingApk = false
            }
        }
    }

    private fun launchApkInstaller(context: Context, file: File) {
        try {
            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            updateDownloadError = com.booru.app.data.Strings.tr(language, "Installation error", "Ошибка установки", "インストールエラー", "安装出错", "설치 오류", "خطأ في التثبيت") + ": ${e.message}"
        }
    }

    fun verifyApkSignature(context: Context, apkFile: File): Boolean {
        return try {
            val pm = context.packageManager
            val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            } ?: return false

            if (archiveInfo.packageName != context.packageName) {
                return false
            }

            val currentInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            }

            if (archiveInfo.longVersionCode < currentInfo.longVersionCode) {
                return false
            }

            val apkSigningInfo = archiveInfo.signingInfo ?: return false
            val curSigningInfo = currentInfo.signingInfo ?: return false

            if (apkSigningInfo.hasMultipleSigners() || curSigningInfo.hasMultipleSigners()) {
                if (apkSigningInfo.hasMultipleSigners() != curSigningInfo.hasMultipleSigners()) return false
                val apkSigners = apkSigningInfo.apkContentsSigners?.map { it.toByteArray() } ?: return false
                val curSigners = curSigningInfo.apkContentsSigners?.map { it.toByteArray() } ?: return false
                if (apkSigners.size != curSigners.size) return false
                apkSigners.all { apkSig -> curSigners.any { curSig -> apkSig.contentEquals(curSig) } } &&
                    curSigners.all { curSig -> apkSigners.any { apkSig -> apkSig.contentEquals(curSig) } }
            } else {
                val apkCurrent = apkSigningInfo.apkContentsSigners?.firstOrNull()?.toByteArray() ?: return false
                val curCurrent = curSigningInfo.apkContentsSigners?.firstOrNull()?.toByteArray() ?: return false

                if (apkCurrent.contentEquals(curCurrent)) {
                    true
                } else {
                    val apkHistory = apkSigningInfo.signingCertificateHistory?.map { it.toByteArray() } ?: emptyList()
                    apkHistory.any { it.contentEquals(curCurrent) }
                }
            }
        } catch (_: Exception) {
            false
        }
    }

    fun ignoreUpdate(version: String) {
        viewModelScope.launch {
            prefs.setIgnoredUpdateVersion(version)
            dismissUpdate()
        }
    }

    fun deleteDownloadedApk() {
        val file = downloadedApkFile
        downloadedApkFile = null
        if (file != null) {
            deleteApkJob = viewModelScope.launch(Dispatchers.IO) {
                try {
                    if (file.exists()) file.delete()
                } catch (_: Exception) {
                }
            }
        }
    }

    fun dismissUpdate() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        updateInfo = null
        downloadedApkFile = null
        isDownloadingUpdate = false
        updateDownloadError = null
    }

    fun clearManualCheckResult() {
        manualCheckResult = null
    }

    fun isBlacklisted(media: RemoteMedia, blacklist: List<String> = tagBlacklist): Boolean {
        return com.booru.app.data.TagBlacklistMatcher.isBlacklisted(media, blacklist)
    }

    private fun updateFavoritesState(list: List<RemoteMedia>) {
        if (list == favoritesList) return
        favoritesList = list
        favoriteKeys = list.mapTo(HashSet()) { it.mediaKey }
        recalculateRecommendationTags()
    }

    private var recommendationJob: Job? = null

    private fun recalculateRecommendationTags() {
        val favorites = favoritesList
        val blacklist = tagBlacklist
        val recorded = recordedRecTagsMap
        recommendationJob?.cancel()
        recommendationJob = viewModelScope.launch {
            val scores = withContext(Dispatchers.Default) {
                computeRecommendationScores(favorites, blacklist, recorded)
            }
            recommendationScores = scores
            recommendationTags = scores.map { it.first }
        }
    }

    fun selectSource(newSource: String) {
        val resolved = BooruRepository.AVAILABLE_SOURCES.firstOrNull { it.equals(newSource, ignoreCase = true) }
            ?: customSources.find { (it.id == newSource || it.key == newSource) && it.enabled }?.id
            ?: newSource
        if (source == resolved) {
            refresh()
            return
        }
        source = resolved
        search(resolved, query, safeMode)
    }

    var needsFeedRefresh by mutableStateOf(false); private set

    private var cachedCredentials: BooruCredentials? = null
    private val customCredentialsCache = HashMap<String, Pair<String, String>>()

    fun getCredentials(): BooruCredentials {
        cachedCredentials?.let { return it }
        val customCreds = mutableMapOf<String, Pair<String, String>>()
        for (cs in customSources) {
            val pair = customCredentialsCache[cs.id]
            if (pair != null && (pair.first.isNotBlank() || pair.second.isNotBlank())) {
                customCreds[cs.id] = pair
                customCreds[cs.key] = pair
            }
        }
        return BooruCredentials(
            rule34UserId = rule34UserId,
            rule34ApiKey = rule34ApiKey,
            gelbooruUserId = gelbooruUserId,
            gelbooruApiKey = gelbooruApiKey,
            customCredentials = customCreds
        ).also { cachedCredentials = it }
    }

    fun refreshFeedIfNeeded() {
        if (needsFeedRefresh) {
            needsFeedRefresh = false
            search(source, query, safeMode)
        }
    }

    fun scrollToTop() {
        scrollToTopTrigger = System.currentTimeMillis()
    }

    fun refresh(isPull: Boolean = false) {
        refreshSeed++
        if (isPull) {
            isPullRefreshing = true
            isTabRefreshing = false
        } else {
            isTabRefreshing = true
            isPullRefreshing = false
        }
        search(source, query, safeMode, isPullRefresh = true)
    }

    private data class FeedParams(
        val source: String,
        val tags: String,
        val safeMode: Boolean,
        val excludeSafe: Boolean,
        val noAi: Boolean,
        val noFurry: Boolean,
        val sortOrder: SortOrder,
        val minScore: Int,
        val contentTypes: Set<ContentType>,
        val blacklist: List<String>,
        val credentials: BooruCredentials,
        val customSources: List<CustomBooruSource>,
        val disabledSourceKeys: Set<String>,
        val recExclude: Set<String> = emptySet(),
        val allowFurry: Boolean = false,
        val recRatio: Float = 0.5f
    )

    private data class FeedBatch(
        val items: List<RemoteMedia>,
        val lastPage: Int,
        val hasMore: Boolean
    )

    private fun snapshotParams(source: String, tags: String, safeMode: Boolean) = FeedParams(
        source = source,
        tags = tags,
        safeMode = safeMode,
        excludeSafe = excludeSafe,
        noAi = noAi,
        noFurry = noFurry,
        sortOrder = sortOrder,
        minScore = minScore,
        contentTypes = selectedContentTypes,
        blacklist = tagBlacklist,
        credentials = getCredentials(),
        customSources = customSources,
        disabledSourceKeys = disabledSources,
        allowFurry = tags.split(TAG_SPLIT_REGEX).any { !it.startsWith("-") && com.booru.app.data.FurryFilter.isFurryTag(it) },
        recRatio = recommendationRatio
    )

    private val recTagPages = HashMap<String, Int>()

    private suspend fun recommendationExclusions(): Set<String> {
        val seen = if (suppressRecording) emptyList() else withContext(Dispatchers.IO) {
            try {
                historyDao.recentKeys(
                    com.booru.app.data.db.HistoryEntity.KIND_VIEW,
                    System.currentTimeMillis() - REC_SEEN_WINDOW_MS,
                    REC_SEEN_LIMIT
                )
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
                emptyList()
            }
        }
        val favorites = favoritesList
        return HashSet<String>(seen.size + favorites.size * 2 + recentRecShown.size).apply {
            addAll(seen)
            addAll(viewedForHistory)
            addAll(recentRecShown)
            favorites.forEach { add(it.mediaKey); add(it.contentKey) }
        }
    }

    private fun advanceRecTagPages(tags: List<String>) {
        for (tag in tags) recTagPages[tag] = (recTagPages[tag] ?: 0) + 1
    }

    private fun activeRecommendationTags(): List<String> {
        val blocked = tagBlacklist.map { it.lowercase() }.toHashSet()
        return recommendationTags
            .filter { TagClassifier.isRecommendationCandidate(it) && it.lowercase() !in blocked }
            .take(REC_ACTIVE_POOL)
    }

    private val FeedParams.popular: Boolean
        get() = sortOrder == SortOrder.SCORE && tags.isBlank() && minScore == 0

    private suspend fun FeedParams.page(tags: String, page: Int, sort: SortOrder = sortOrder, limit: Int = BooruRepository.PAGE_SIZE, excludeSources: Set<String> = emptySet()): SearchPage =
        repo.searchPage(
            source = source,
            tags = tags,
            safeMode = safeMode,
            excludeSafe = excludeSafe,
            noAi = noAi,
            page = page,
            sortOrder = if (popular && sort != SortOrder.RANDOM) SortOrder.NEWEST else sort,
            contentTypes = contentTypes,
            credentials = credentials,
            customSources = customSources,
            limit = limit,
            excludeSources = excludeSources + disabledSourceKeys,
            popular = popular,
            excludeTags = blacklist,
            minScore = minScore
        )

    private fun FeedParams.accepts(item: RemoteMedia): Boolean {
        if (com.booru.app.data.TagBlacklistMatcher.isBlacklisted(item, blacklist)) return false
        if (noFurry && !allowFurry && com.booru.app.data.FurryFilter.isFurryPost(item.tags)) return false
        if (minScore > 0 && !item.sourceId.equals("realbooru", ignoreCase = true) && !item.source.equals("realbooru", ignoreCase = true) && item.score < minScore) return false
        if (contentTypes.isEmpty()) return true
        return (contentTypes.contains(ContentType.PHOTOS) && !item.isVideo && !item.isGif) ||
            (contentTypes.contains(ContentType.VIDEOS) && item.isVideo) ||
            (contentTypes.contains(ContentType.GIFS) && item.isGif)
    }

    private suspend fun FeedParams.recommendationPage(page: Int, recTags: List<String>, tagPages: Map<String, Int>, existingKeys: Set<String>): Pair<List<RemoteMedia>, Boolean> = coroutineScope {
        val general = async {
            try {
                Result.success(page(tags = "", page = page, sort = sortOrder))
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
        val tagged = recTags.map { recTag ->
            async {
                try {
                    Result.success(page(tags = recTag, page = tagPages[recTag] ?: 0, limit = REC_TAG_PAGE_LIMIT, excludeSources = REC_TAG_EXCLUDED_SOURCES))
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
        }
        val generalResult = general.await()
        val taggedResults = tagged.awaitAll()
        if (generalResult.isFailure && taggedResults.none { it.isSuccess }) {
            throw generalResult.exceptionOrNull() ?: BooruException("Failed to load data")
        }
        val genList = generalResult.getOrNull()?.items.orEmpty().filter { accepts(it) }
        val tagLists = taggedResults.map { r ->
            r.getOrNull()?.items.orEmpty().filter { accepts(it) && it.mediaKey !in recExclude && it.contentKey !in recExclude }
        }
        val blended = withContext(Dispatchers.Default) {
            blendRecommendationFeed(
                genList,
                tagLists,
                recRatio,
                existingKeys,
                maxPerTag = (REC_MAX_PER_TAG * (0.5f + recRatio)).toInt().coerceIn(3, REC_TAG_PAGE_LIMIT)
            )
        }
        val hasMore = (generalResult.getOrNull()?.rawCount ?: 0) > 0 || taggedResults.any { (it.getOrNull()?.rawCount ?: 0) > 0 }
        blended to hasMore
    }

    private suspend fun FeedParams.fetchFeed(startPage: Int, existingKeys: Set<String>, recTags: List<String>?, tagPages: Map<String, Int> = emptyMap()): FeedBatch {
        val (firstItems, firstHasMore) = if (recTags != null) {
            recommendationPage(startPage, recTags, tagPages, existingKeys)
        } else {
            val result = page(tags = tags, page = startPage)
            result.items to (result.rawCount > 0)
        }

        val seen = existingKeys.toHashSet()
        val collected = mutableListOf<RemoteMedia>()
        suspend fun absorb(items: List<RemoteMedia>): Int {
            val accepted = withContext(Dispatchers.Default) { items.filter { accepts(it) } }
            var added = 0
            for (item in accepted) {
                if (item.mediaKey in seen || item.contentKey in seen) continue
                seen.add(item.mediaKey)
                seen.add(item.contentKey)
                collected.add(item)
                added++
            }
            return added
        }
        absorb(firstItems)

        var lastPage = startPage
        var hasMore = firstHasMore
        val target = if (contentTypes.isNotEmpty() || minScore > 0) FILTERED_TARGET_COUNT else 1
        val maxExtraPages = if (contentTypes.isNotEmpty() || minScore > 0) 8 else 3
        var extraPages = 0
        var dryPages = 0
        val extraSort = sortOrder
        while (hasMore && collected.size < target && extraPages < maxExtraPages && dryPages < 3) {
            lastPage++
            extraPages++
            val next = page(tags = tags, page = lastPage, sort = extraSort)
            hasMore = next.rawCount > 0
            if (absorb(next.items) == 0) dryPages++ else dryPages = 0
        }
        return FeedBatch(collected, lastPage, hasMore)
    }

    private fun hasInternet(): Boolean = runCatching {
        val cm = connectivity ?: return@runCatching true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return@runCatching false
        caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            (caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) ||
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN))
    }.getOrDefault(true)

    private fun describeFailure(e: Throwable): String {
        val lang = language
        val sourceKey = when (e) {
            is BooruBlockedException -> e.sourceKey
            is BooruAuthException -> e.sourceKey
            is BooruTimeoutException -> e.sourceKey
            else -> source
        }
        val name = getSourceDisplayName(sourceKey)
        return when {
            e is BooruBlockedException -> com.booru.app.data.Strings.sourceBlockedDesc(name, lang)
            e is BooruAuthException -> com.booru.app.data.Strings.authErrorDesc(name, e.statusCode, lang)
            e is BooruTimeoutException || e is java.net.SocketTimeoutException -> com.booru.app.data.Strings.timeoutErrorDesc(name, lang)
            (e is BooruNetworkException || e is IOException) && !hasInternet() -> com.booru.app.data.Strings.offlineDesc(lang)
            (e is BooruNetworkException || e is IOException) && sourceKey == BooruRepository.SOURCE_ALL -> com.booru.app.data.Strings.sourcesUnreachableDesc(lang)
            e is BooruNetworkException || e is IOException -> com.booru.app.data.Strings.sourceUnreachableDesc(name, lang)
            else -> e.message ?: com.booru.app.data.Strings.failedToLoad(lang)
        }
    }

    private fun applyFailure(e: Throwable, keepResults: Boolean) {
        if (!keepResults) {
            results = emptyList()
            hasMore = false
        }
        isTimeoutError = e is BooruTimeoutException || e is java.net.SocketTimeoutException
        isBlockedError = e is BooruBlockedException
        val transportFailure = !isTimeoutError && (e is BooruNetworkException || e is IOException)
        val online = hasInternet()
        isNetworkError = transportFailure && !online
        isUnreachableError = transportFailure && online
        when (e) {
            is BooruAuthException -> {
                isAuthError = true
                authErrorSource = e.sourceKey
                authErrorCode = e.statusCode
            }
            is BooruHttpException -> {
                isAuthError = e.statusCode == 401 || e.statusCode == 403
                authErrorSource = e.sourceKey
                authErrorCode = e.statusCode
            }
            is BooruBlockedException -> {
                isAuthError = false
                authErrorSource = e.sourceKey
                authErrorCode = null
            }
            else -> {
                isAuthError = false
                authErrorSource = null
                authErrorCode = null
            }
        }
        error = e.message ?: "Failed to load data"
    }

    fun search(
        source: String = this.source,
        tags: String = this.query,
        safeMode: Boolean = this.safeMode,
        isPullRefresh: Boolean = false
    ) {
        val searchGen = ++currentSearchGeneration
        if (!isPullRefresh) recTagPages.clear()
        val shownKeys = if (isPullRefresh && tags.isBlank()) {
            HashSet<String>().apply { results.forEach { add(it.mediaKey); add(it.contentKey) } }
        } else {
            emptySet()
        }
        searchJob?.cancel()
        loadMoreJob?.cancel()
        tagCountJob?.cancel()
        aiScanJobs.forEach { it.cancel() }
        aiScanJobs.clear()
        loadMoreToken++
        loadingMore = false
        loadMoreError = false
        emptyLoadMoreStreak = 0

        this.source = source
        this.query = tags
        this.safeMode = safeMode
        needsFeedRefresh = false
        currentPage = 0
        hasMore = true
        val keepResults = isPullRefresh && results.isNotEmpty()
        if (!isPullRefresh && fullscreenState?.isFromResults == true) fullscreenState = null
        if (isPullRefresh) {
            isRefreshing = true
        } else {
            loading = true
            isRefreshing = false
            isPullRefreshing = false
            isTabRefreshing = false
            results = emptyList()
        }
        error = null
        isNetworkError = false
        isTimeoutError = false
        isBlockedError = false
        isUnreachableError = false
        isAuthError = false
        authErrorSource = null
        authErrorCode = null

        val trimmedTags = tags.trim()
        activeTagCount = if (trimmedTags.isNotEmpty()) {
            tagSuggestions.find { it.value.equals(trimmedTags, ignoreCase = true) }?.count ?: 0
        } else 0

        if (trimmedTags.isNotEmpty() && !suppressRecording && !isPullRefresh) {
            val now = System.currentTimeMillis()
            val last = lastRecordedSearch
            if (last == null || !last.first.equals(trimmedTags, ignoreCase = true) || now - last.second > SEARCH_DEDUPE_MS) {
                lastRecordedSearch = trimmedTags to now
                recordHistory(com.booru.app.data.db.HistoryEntity.search(trimmedTags))
                viewModelScope.launch {
                    try {
                        prefs.saveSearchQuery(trimmedTags)
                        prefs.recordSearchTags(trimmedTags.split(TAG_SPLIT_REGEX))
                    } catch (c: CancellationException) {
                        throw c
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to record search: ${e.message}", e)
                    }
                }
            }
        }
        if (trimmedTags.isNotEmpty() && activeTagCount == 0 && !trimmedTags.contains(" ")) {
            val lookupSources = customSources
            tagCountJob = viewModelScope.launch {
                val match = runCatching { repo.getTagSuggestions(source, trimmedTags, lookupSources) }
                    .getOrDefault(emptyList())
                    .find { it.value.equals(trimmedTags, ignoreCase = true) }
                if (match != null && match.count > 0 && searchGen == currentSearchGeneration) {
                    activeTagCount = match.count
                }
            }
        }

        val params = snapshotParams(source, tags, safeMode)
        val useRecBlend = source == BooruRepository.SOURCE_ALL &&
            trimmedTags.isEmpty() &&
            recommendationRatio > 0.05f &&
            sortOrder == SortOrder.NEWEST &&
            minScore == 0
        val recTags = if (useRecBlend) {
            val active = activeRecommendationTags()
            if (active.size <= REC_TAGS_PER_PAGE) active else active.shuffled(java.util.Random(System.nanoTime() + refreshSeed)).take(REC_TAGS_PER_PAGE)
        } else emptyList()

        val tagPages = recTags.associateWith { recTagPages[it] ?: 0 }

        searchJob = viewModelScope.launch {
            try {
                val feedParams = if (recTags.isNotEmpty()) params.copy(recExclude = recommendationExclusions()) else params
                var usedRecTags = recTags.isNotEmpty()
                var batch = feedParams.fetchFeed(0, if (usedRecTags) shownKeys else emptySet(), recTags.ifEmpty { null }, tagPages)
                if (batch.items.isEmpty() && usedRecTags) {
                    usedRecTags = false
                    batch = feedParams.fetchFeed(0, emptySet(), null)
                }
                var emptyRounds = 0
                while (batch.hasMore && emptyRounds < EMPTY_FIRST_PAGE_ROUNDS && batch.items.isNotEmpty() && batch.items.all { isNotInterested(it) }) {
                    emptyRounds++
                    usedRecTags = false
                    batch = feedParams.fetchFeed(batch.lastPage + 1, emptySet(), null)
                }
                if (searchGen != currentSearchGeneration) return@launch
                if (usedRecTags) advanceRecTagPages(recTags)
                currentPage = batch.lastPage
                val visibleItems = batch.items.filterNot { isNotInterested(it) }.distinctBy { it.contentKey }
                results = visibleItems
                hasMore = batch.hasMore
                lastFeedLoadedAt = android.os.SystemClock.elapsedRealtime()
                commitPaging()
                resultsEpoch++
                if (usedRecTags && visibleItems.isNotEmpty()) {
                    recordRecShown(visibleItems)
                }
                scanForAiTraces(visibleItems, searchGen)
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                if (searchGen == currentSearchGeneration) {
                    if (keepResults) {
                        currentPage = committedPage
                        hasMore = committedHasMore
                        recTagPages.clear()
                        recTagPages.putAll(committedRecTagPages)
                    }
                    applyFailure(e, keepResults)
                }
            } finally {
                if (searchGen == currentSearchGeneration) {
                    loading = false
                    isRefreshing = false
                    isPullRefreshing = false
                    isTabRefreshing = false
                }
            }
        }
    }

    private fun commitPaging() {
        committedPage = currentPage
        committedHasMore = hasMore
        committedRecTagPages.clear()
        committedRecTagPages.putAll(recTagPages)
    }

    fun loadMore() {
        if (loading || isRefreshing || loadingMore || !hasMore || loadMoreError) return
        val searchGen = currentSearchGeneration
        val token = ++loadMoreToken
        val targetPage = currentPage + 1
        val params = snapshotParams(source, query, safeMode)
        val useRecBlend = source == BooruRepository.SOURCE_ALL &&
            query.isBlank() &&
            recommendationRatio > 0.05f &&
            sortOrder == SortOrder.NEWEST &&
            minScore == 0
        val recTags = if (useRecBlend) {
            val active = activeRecommendationTags()
            if (active.size <= REC_TAGS_PER_PAGE) {
                active
            } else {
                val startIndex = (targetPage * REC_TAGS_PER_PAGE) % active.size
                (0 until REC_TAGS_PER_PAGE).map { offset -> active[(startIndex + offset) % active.size] }
            }
        } else emptyList()
        val existingKeys = HashSet<String>().apply { results.forEach { add(it.mediaKey); add(it.contentKey) } }
        val tagPages = recTags.associateWith { recTagPages[it] ?: 0 }

        loadMoreJob?.cancel()
        loadingMore = true
        loadMoreJob = viewModelScope.launch {
            try {
                val feedParams = if (recTags.isNotEmpty()) params.copy(recExclude = recommendationExclusions()) else params
                val batch = feedParams.fetchFeed(targetPage, existingKeys, recTags.ifEmpty { null }, tagPages)
                if (searchGen != currentSearchGeneration) return@launch
                advanceRecTagPages(recTags)
                currentPage = batch.lastPage
                val filteredNew = batch.items.filterNot { isNotInterested(it) }
                val currentResults = results
                val updated = withContext(Dispatchers.Default) {
                    (currentResults + filteredNew).distinctBy { it.mediaKey }.distinctBy { it.contentKey }
                }
                if (searchGen != currentSearchGeneration) return@launch
                if (updated.size > currentResults.size) {
                    val addedItems = updated.drop(currentResults.size)
                    emptyLoadMoreStreak = 0
                    results = updated
                    hasMore = batch.hasMore
                    scanForAiTraces(addedItems, searchGen)
                } else {
                    emptyLoadMoreStreak++
                    hasMore = batch.hasMore && emptyLoadMoreStreak < 3
                }
                commitPaging()
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                Log.w(TAG, "Failed to load more items: ${e.message}", e)
                if (searchGen == currentSearchGeneration) {
                    val isAuthFailure = e is BooruAuthException || (e is BooruHttpException && (e.statusCode == 401 || e.statusCode == 403))
                    if (isAuthFailure || results.isEmpty()) hasMore = false else loadMoreError = true
                }
            } finally {
                if (token == loadMoreToken) loadingMore = false
            }
        }
    }

    fun retryLoadMore() {
        loadMoreError = false
        loadMore()
    }

    fun searchTag(tag: String, targetSource: String = source) {
        val cleanTag = tag.trim().removeSuffix(",").removePrefix(",").trim().replace(" ", "_")
        val finalSource = BooruRepository.AVAILABLE_SOURCES.firstOrNull { it.equals(targetSource, ignoreCase = true) }
            ?: customSources.find { (it.id == targetSource || it.key == targetSource) && it.enabled }?.id
            ?: source
        source = finalSource
        showOfflinePosts = false
        search(finalSource, cleanTag, safeMode)
    }

    var suggestionsLoading by mutableStateOf(false); private set
    private val suggestionCache = object : LinkedHashMap<String, List<TagSuggestion>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<TagSuggestion>>?): Boolean = size > 48
    }

    fun fetchTagSuggestions(input: String) {
        suggestionJob?.cancel()
        val token = input.trim().trimStart('-', '~', '+').trimEnd('*').lowercase()
        if (token.length < 2) {
            tagSuggestions = emptyList()
            suggestionsLoading = false
            return
        }
        val cacheKey = "$source|$token"
        suggestionCache[cacheKey]?.let {
            tagSuggestions = it
            suggestionsLoading = false
            return
        }
        val lookupSource = source
        val lookupCustom = customSources
        suggestionJob = viewModelScope.launch {
            delay(SUGGESTION_DEBOUNCE_MS)
            suggestionsLoading = true
            try {
                val suggestions = repo.getTagSuggestions(lookupSource, token, lookupCustom)
                if (suggestions.isNotEmpty()) suggestionCache[cacheKey] = suggestions
                tagSuggestions = suggestions
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
                tagSuggestions = emptyList()
            } finally {
                suggestionsLoading = false
            }
        }
    }

    fun clearTagSuggestions() {
        suggestionJob?.cancel()
        suggestionsLoading = false
        tagSuggestions = emptyList()
    }

    private val favoriteMediaJobs = HashMap<String, Job>()

    private val removedFavorites = HashMap<String, FavoriteEntity>()
    private val removedFavoriteIndices = HashMap<String, Int>()

    private fun insertFavoriteAt(media: RemoteMedia, index: Int?) {
        val list = favoritesList.toMutableList()
        list.add((index ?: 0).coerceIn(0, list.size), media)
        favoritesList = list
    }

    fun restoreFavorite(media: RemoteMedia) {
        if (media.mediaKey !in favoriteKeys) toggleFavorite(media, restore = true)
    }

    fun toggleFavorite(media: RemoteMedia, restore: Boolean = false) {
        val key = media.mediaKey
        val wasFav = key in favoriteKeys
        if (wasFav) {
            val index = favoritesList.indexOfFirst { it.mediaKey == key }
            if (index >= 0) removedFavoriteIndices[key] = index
            favoriteKeys = favoriteKeys - key
            favoritesList = favoritesList.filterNot { it.mediaKey == key }
        } else {
            val restoreIndex = removedFavoriteIndices.remove(key)
            favoriteKeys = favoriteKeys + key
            insertFavoriteAt(media, if (restore) restoreIndex else null)
        }
        recalculateRecommendationTags()
        val recordTags = !wasFav && !suppressRecording
        if (recordTags) resolveTagCategories(media)
        viewModelScope.launch {
            try {
                favoriteMutex.withLock {
                    if (wasFav) {
                        favoriteDao.getByKey(key)?.let { removedFavorites[key] = it }
                        favoriteDao.deleteByKey(key)
                    } else {
                        val previous = removedFavorites.remove(key)
                        favoriteDao.insert(if (restore && previous != null) previous else FavoriteEntity.fromRemoteMedia(media))
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                Log.w(TAG, "Favorite update failed: ${e.message}", e)
                if (wasFav && key !in favoriteKeys) {
                    favoriteKeys = favoriteKeys + key
                    insertFavoriteAt(media, removedFavoriteIndices.remove(key))
                } else if (!wasFav && key in favoriteKeys) {
                    favoriteKeys = favoriteKeys - key
                    favoritesList = favoritesList.filterNot { it.mediaKey == key }
                    favoriteMediaJobs.remove(key)?.cancel()
                    BooruCacheManager.removeFavoriteMedia(getApplication(), media, favoritesList)
                }
                recalculateRecommendationTags()
                postMessage(favoriteErrorMessage())
                return@launch
            }
            if (recordTags) {
                try {
                    prefs.recordFavoriteTags(media.tags)
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to record favorite tags: ${e.message}", e)
                }
            }
        }
        favoriteMediaJobs.remove(key)?.cancel()
        val job = viewModelScope.launch {
            try {
                if (wasFav) {
                    delay(FAVORITE_MEDIA_REMOVE_DELAY_MS)
                    BooruCacheManager.removeFavoriteMedia(getApplication(), media, favoritesList)
                } else {
                    BooruCacheManager.saveFavoriteMedia(getApplication(), media)
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                Log.w(TAG, "Favorite media sync failed: ${e.message}")
            } finally {
                if (favoriteMediaJobs[key] === coroutineContext[Job]) favoriteMediaJobs.remove(key)
            }
        }
        favoriteMediaJobs[key] = job
    }

    fun clearFavorites() {
        favoriteMediaJobs.values.forEach { it.cancel() }
        favoriteMediaJobs.clear()
        viewModelScope.launch {
            favoriteMutex.withLock {
                try {
                    favoriteDao.clearAll()
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to clear favorites: ${e.message}", e)
                    postMessage(favoriteErrorMessage())
                    return@withLock
                }
                favoritesList = emptyList()
                favoriteKeys = emptySet()
                favoriteFolders = emptyMap()
                removedFavorites.clear()
                removedFavoriteIndices.clear()
                recalculateRecommendationTags()
                try {
                    prefs.clearFavoriteFolders()
                } catch (c: CancellationException) {
                    throw c
                } catch (_: Exception) {
                }
                try {
                    BooruCacheManager.pruneOrphanedFavoritesMedia(getApplication(), emptyList())
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to prune favorites media: ${e.message}", e)
                }
            }
        }
    }

    private fun keysNotSavedMessage(): String = com.booru.app.data.Strings.tr(
        language,
        "Keys work until restart: secure storage is unavailable",
        "Ключи работают до перезапуска: защищённое хранилище недоступно",
        "キーは再起動まで有効です：安全なストレージを利用できません",
        "密钥仅在重启前有效：安全存储不可用",
        "키는 재시작 전까지만 유지됩니다: 보안 저장소를 사용할 수 없습니다",
        "المفاتيح تعمل حتى إعادة التشغيل: التخزين الآمن غير متاح"
    )

    private fun favoriteErrorMessage(): String = com.booru.app.data.Strings.tr(
        language,
        "Couldn't update favorites",
        "Не удалось обновить избранное",
        "お気に入りを更新できませんでした",
        "无法更新收藏",
        "즐겨찾기를 업데이트할 수 없습니다",
        "تعذّر تحديث المفضلة"
    )

    fun isFavorite(media: RemoteMedia): Boolean {
        return media.mediaKey in favoriteKeys
    }

    fun updateThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            prefs.setThemeMode(mode)
            themeMode = mode
            rememberAppearance()
        }
    }

    fun updatePalette(palette: AppPalette) {
        viewModelScope.launch {
            prefs.setPalette(palette)
            this@GalleryViewModel.palette = palette
            rememberAppearance()
        }
    }

    fun updateLanguage(lang: AppLanguage) {
        viewModelScope.launch {
            prefs.setLanguage(lang)
            language = lang
            rememberAppearance()
        }
    }

    fun applyAllFilters(
        contentTypes: Set<ContentType>,
        sortOrder: SortOrder,
        safeMode: Boolean,
        excludeSafe: Boolean,
        noAi: Boolean,
        noFurry: Boolean = this.noFurry,
        minScore: Int = this.minScore
    ) {
        val cleanMinScore = minScore.coerceIn(0, 100_000)
        val changed = this.selectedContentTypes != contentTypes ||
                this.sortOrder != sortOrder ||
                this.safeMode != safeMode ||
                this.excludeSafe != excludeSafe ||
                this.noAi != noAi ||
                this.noFurry != noFurry ||
                this.minScore != cleanMinScore
        this.selectedContentTypes = contentTypes
        this.sortOrder = sortOrder
        this.safeMode = safeMode
        this.excludeSafe = excludeSafe
        this.noAi = noAi
        this.noFurry = noFurry
        this.minScore = cleanMinScore
        repo.excludeFurry = noFurry
        if (changed) {
            viewModelScope.launch {
                prefs.setAllFilters(safeMode, excludeSafe, noAi, noFurry, sortOrder, contentTypes, cleanMinScore)
            }
            search(source, query, safeMode, isPullRefresh = false)
        }
    }

    fun toggleIncognito() {
        val enabled = !isIncognito
        isIncognito = enabled
        BooruApplication.isIncognito = enabled
        incognitoLoaded = true
        viewModelScope.launch {
            try {
                prefs.setIncognito(enabled)
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                Log.w(TAG, "Failed to persist incognito mode: ${e.message}", e)
            }
        }
    }

    fun updateRecommendationRatio(ratio: Float) {
        recommendationRatio = ratio.coerceIn(0f, 1f)
        viewModelScope.launch {
            prefs.setRecommendationRatio(ratio)
        }
    }

    var hasUnlockedSession by mutableStateOf(false); private set
    var lastBackgroundAt = 0L; private set
    var isBackgrounded = false; private set

    fun markSessionUnlocked(now: Long) {
        hasUnlockedSession = true
        lastBackgroundAt = now
        isBackgrounded = false
    }

    fun markSessionLocked() {
        hasUnlockedSession = false
    }

    fun markBackgrounded(now: Long) {
        lastBackgroundAt = now
        isBackgrounded = true
    }

    private fun recordRecShown(items: List<RemoteMedia>) {
        val keys = items.take(24).flatMap { listOf(it.mediaKey, it.contentKey) }.distinct()
        if (keys.isEmpty()) return
        recentRecShown.addAll(keys)
        while (recentRecShown.size > 240) {
            val iterator = recentRecShown.iterator()
            if (iterator.hasNext()) {
                iterator.next().let { iterator.remove() }
            } else {
                break
            }
        }
        if (!suppressRecording) {
            viewModelScope.launch {
                try {
                    prefs.addRecentRecShownKeys(keys)
                } catch (c: CancellationException) {
                    throw c
                } catch (_: Exception) {
                }
            }
        }
    }

    fun markForegrounded() {
        val now = android.os.SystemClock.elapsedRealtime()
        val awayMs = if (isBackgrounded) now - lastBackgroundAt else 0L
        val feedAgeMs = if (lastFeedLoadedAt > 0L) now - lastFeedLoadedAt else 0L
        isBackgrounded = false
        if (fullscreenState != null || showOfflinePosts || loading || isRefreshing) return
        val onBrowseFeed = query.isBlank()
        if (!onBrowseFeed && awayMs >= RETURN_TO_RECOMMENDATIONS_MS) {
            search(BooruRepository.SOURCE_ALL, "", safeMode)
            scrollToTopTrigger++
        } else if (onBrowseFeed && (awayMs >= FEED_STALE_MS || feedAgeMs >= FEED_STALE_MS)) {
            refresh(isPull = false)
            scrollToTopTrigger++
        }
    }

    fun setBiometricLock(enabled: Boolean, timeoutMin: Int = biometricLockTimeoutMin) {
        if (enabled && !getApplication<Application>().isDeviceAuthenticationAvailable()) {
            postMessage(com.booru.app.data.Strings.biometricUnavailable(language))
            return
        }
        biometricLockEnabled = enabled
        biometricLockTimeoutMin = timeoutMin
        if (enabled) markSessionUnlocked(android.os.SystemClock.elapsedRealtime())
        viewModelScope.launch {
            prefs.setBiometricLockEnabled(enabled)
            prefs.setBiometricLockTimeoutMin(timeoutMin)
        }
    }

    fun setBiometricLockTimeout(timeoutMin: Int) {
        biometricLockTimeoutMin = timeoutMin
        viewModelScope.launch {
            prefs.setBiometricLockTimeoutMin(timeoutMin)
        }
    }

    fun getMediaFolder(media: RemoteMedia): String? =
        favoriteFolders[media.mediaKey] ?: media.id.takeIf { it.isNotBlank() }?.let { favoriteFolders[it] }

    fun setMediaFolder(media: RemoteMedia, folder: String?) {
        val map = favoriteFolders.toMutableMap()
        val legacyKey = media.id.takeIf { it.isNotBlank() && map.containsKey(it) }
        if (legacyKey != null) map.remove(legacyKey)
        if (folder == null) map.remove(media.mediaKey) else map[media.mediaKey] = folder
        favoriteFolders = map
        viewModelScope.launch {
            if (legacyKey != null) prefs.setMediaFolder(legacyKey, null)
            prefs.setMediaFolder(media.mediaKey, folder)
        }
    }

    fun addCustomFolder(name: String) {
        val clean = name.trim()
        if (clean.isBlank() || clean.equals("All", ignoreCase = true) || clean.equals("Все", ignoreCase = true) || customFolders.any { it.equals(clean, ignoreCase = true) }) return
        if (clean !in customFolders) {
            customFolders = customFolders + clean
        }
        viewModelScope.launch {
            prefs.addCustomFolder(clean)
        }
    }

    fun removeCustomFolder(name: String) {
        customFolders = customFolders - name
        val orphaned = favoriteFolders.filterValues { it == name }.keys
        if (orphaned.isNotEmpty()) favoriteFolders = favoriteFolders - orphaned
        viewModelScope.launch {
            prefs.removeCustomFolder(name)
        }
    }

    fun setGridColumns(cols: Int) {
        gridColumnsCount = cols.coerceIn(0, 3)
        viewModelScope.launch {
            prefs.setGridColumnsCount(cols)
        }
    }

    var clearCacheOnLaunch by mutableStateOf(BooruCacheManager.isClearOnLaunchEnabled(application)); private set

    fun updateClearCacheOnLaunch(enabled: Boolean) {
        clearCacheOnLaunch = enabled
        BooruCacheManager.setClearOnLaunchEnabled(getApplication(), enabled)
    }

    fun updateDataSaverOnMobile(enabled: Boolean) {
        dataSaverOnMobile = enabled
        viewModelScope.launch { prefs.setDataSaverOnMobile(enabled) }
    }

    override fun onCleared() {
        try {
            connectivity?.unregisterNetworkCallback(networkCallback)
        } catch (_: Exception) {
        }
    }

    private val credentialWriteMutex = Mutex()

    private fun writeCredentials(onWritten: () -> Unit = {}, write: () -> Boolean) {
        viewModelScope.launch {
            val stored = credentialWriteMutex.withLock {
                withContext(Dispatchers.IO) { runCatching(write).getOrDefault(false) }
            }
            if (!stored) postMessage(keysNotSavedMessage())
            onWritten()
        }
    }

    fun saveRule34Keys(userId: String, apiKey: String) {
        writeCredentials { secureStorage.setRule34UserId(userId) and secureStorage.setRule34ApiKey(apiKey) }
        rule34UserId = userId.trim()
        rule34ApiKey = apiKey.trim()
        cachedCredentials = null
        needsFeedRefresh = true
        if (source == BooruRepository.SOURCE_RULE34 || source == BooruRepository.SOURCE_ALL || isAuthError) {
            search(source, query, safeMode)
        }
    }

    fun saveGelbooruKeys(userId: String, apiKey: String) {
        writeCredentials { secureStorage.setGelbooruUserId(userId) and secureStorage.setGelbooruApiKey(apiKey) }
        gelbooruUserId = userId.trim()
        gelbooruApiKey = apiKey.trim()
        cachedCredentials = null
        needsFeedRefresh = true
        if (source == BooruRepository.SOURCE_GELBOORU || source == BooruRepository.SOURCE_ALL || isAuthError) {
            search(source, query, safeMode)
        }
    }

    fun removeFromHistory(query: String) {
        viewModelScope.launch { prefs.removeSearchQuery(query) }
    }

    fun clearHistory() {
        viewModelScope.launch { prefs.clearSearchHistory() }
    }

    fun clearRecommendationMemory(onDone: () -> Unit = {}) {
        searchJob?.cancel()
        loadMoreJob?.cancel()
        needsFeedRefresh = true
        source = BooruRepository.SOURCE_ALL
        query = ""
        recordedRecTagsMap = emptyMap()
        viewedForRecommendations.clear()
        notInterestedKeys.clear()
        recentRecShown.clear()
        recalculateRecommendationTags()
        viewModelScope.launch {
            prefs.clearRecommendationData()
            prefs.clearNotInterestedKeys()
            recalculateRecommendationTags()
            onDone()
        }
    }

    fun addBlacklistedTag(tag: String) {
        val clean = tag.trim().lowercase()
        if (clean.isBlank()) return
        if (results.isNotEmpty()) {
            results = results.filterNot { isBlacklisted(it, tagBlacklist + clean) }
        }
        if (results.size < BooruRepository.PAGE_SIZE / 2) needsFeedRefresh = true
        viewModelScope.launch {
            prefs.addTagToBlacklist(clean)
        }
    }

    fun removeBlacklistedTag(tag: String) {
        needsFeedRefresh = true
        viewModelScope.launch {
            prefs.removeTagFromBlacklist(tag)
        }
    }

    fun clearBlacklist() {
        needsFeedRefresh = true
        viewModelScope.launch {
            prefs.clearTagBlacklist()
        }
    }

    fun clearError() {
        error = null
        isAuthError = false
        authErrorSource = null
        authErrorCode = null
        isNetworkError = false
        isTimeoutError = false
        isBlockedError = false
        isUnreachableError = false
    }

    var disabledSources by mutableStateOf<Set<String>>(emptySet()); private set

    val toggleableSources: List<String>
        get() = BooruRepository.AVAILABLE_SOURCES.filter { it in BUILT_IN_SOURCE_KEYS }

    fun isSourceEnabled(source: String): Boolean =
        BUILT_IN_SOURCE_KEYS[source]?.let { it !in disabledSources } ?: true

    fun setSourceEnabled(source: String, enabled: Boolean) {
        val key = BUILT_IN_SOURCE_KEYS[source] ?: return
        val updated = if (enabled) disabledSources - key else disabledSources + key
        if (updated.size >= BUILT_IN_SOURCE_KEYS.size) return
        disabledSources = updated
        viewModelScope.launch { prefs.setDisabledSources(updated) }
        if (!enabled && this.source == source) {
            selectSource(BooruRepository.SOURCE_ALL)
        } else if (this.source == BooruRepository.SOURCE_ALL) {
            needsFeedRefresh = true
        }
    }

    fun updateImageQuality(quality: ImageQuality) {
        imageQuality = quality
        viewModelScope.launch { prefs.setImageQuality(quality) }
    }

    fun getCustomSourceApiKey(sourceId: String): String =
        customCredentialsCache[sourceId]?.first.orEmpty()

    fun getCustomSourceUserId(sourceId: String): String =
        customCredentialsCache[sourceId]?.second.orEmpty()

    fun addCustomSource(
        source: CustomBooruSource,
        apiKey: String = "",
        userId: String = ""
    ): Boolean {
        if (!isHttpsBooruUrl(source.baseUrl)) {
            postMessage(com.booru.app.data.Strings.customSourceUrlError(language))
            return false
        }
        if (isBuiltInSourceName(source.name)) {
            postMessage(com.booru.app.data.Strings.customSourceNameError(language))
            return false
        }
        if (source.name.isBlank()) {
            postMessage(com.booru.app.data.Strings.emptySourceNameError(language))
            return false
        }
        val safeSource = source.copy(baseUrl = sanitizeBooruBaseUrl(source.baseUrl))
        val trimmedKey = apiKey.trim()
        val trimmedUser = userId.trim()
        if (trimmedKey.isNotBlank() || trimmedUser.isNotBlank()) {
            customCredentialsCache[safeSource.id] = trimmedKey to trimmedUser
        } else {
            customCredentialsCache.remove(safeSource.id)
        }
        val updated = customSources.filterNot { it.id == safeSource.id } + safeSource
        customSources = updated
        cachedCredentials = null
        viewModelScope.launch { prefs.saveCustomSources(updated) }
        writeCredentials(
            onWritten = {
                cachedCredentials = null
                if (this.source == safeSource.id || this.source == safeSource.key) search(this.source, query, safeMode)
            }
        ) {
            if (!secureStorage.isSecureStorageAvailable) return@writeCredentials (trimmedKey.isBlank() && trimmedUser.isBlank())
            val keyOk = if (trimmedKey.isNotBlank()) secureStorage.setCustomApiKey(safeSource.id, trimmedKey)
                else secureStorage.removeCustomApiKey(safeSource.id)
            val userOk = if (trimmedUser.isNotBlank()) secureStorage.setCustomUserId(safeSource.id, trimmedUser)
                else secureStorage.removeCustomUserId(safeSource.id)
            keyOk && userOk
        }
        return true
    }

    fun removeCustomSource(sourceId: String) {
        val target = customSources.find { it.id == sourceId }
        val updated = customSources.filterNot { it.id == sourceId }
        customCredentialsCache.remove(sourceId)
        customSources = updated
        cachedCredentials = null
        viewModelScope.launch {
            prefs.saveCustomSources(updated)
            credentialWriteMutex.withLock {
                withContext(Dispatchers.IO) {
                    try {
                        secureStorage.removeCustomCredentials(sourceId)
                    } catch (_: Exception) {
                    }
                }
            }
        }
        val isCurrentSourceDeleted = target != null && (
                source.equals(target.id, ignoreCase = true) ||
                        source.equals(target.key, ignoreCase = true)
                )
        if (isCurrentSourceDeleted || availableSources.none { it.equals(source, ignoreCase = true) }) {
            search(BooruRepository.SOURCE_ALL, query, safeMode)
        }
    }

    val availableSources: List<String>
        get() = BooruRepository.AVAILABLE_SOURCES.filter { isSourceEnabled(it) } + customSources.filter { it.enabled }.map { it.id }

    fun resolveMediaUrl(media: RemoteMedia): String = when (imageQuality) {
        ImageQuality.ORIGINAL ->
            if (isDataSaverActive) media.sample.ifBlank { media.url.ifBlank { media.preview } }
            else media.url.ifBlank { media.sample.ifBlank { media.preview } }
        ImageQuality.SAVER    -> media.preview.ifBlank { media.sample.ifBlank { media.url } }
        ImageQuality.SAMPLE   -> media.sample.ifBlank { media.url.ifBlank { media.preview } }
    }

    fun resolveVideoUrl(media: RemoteMedia): String {
        if (!media.isVideo) return resolveMediaUrl(media)
        return when (effectiveImageQuality) {
            ImageQuality.ORIGINAL -> media.url.ifBlank { media.sample }
            ImageQuality.SAMPLE, ImageQuality.SAVER -> {
                val sampleClean = media.sample.substringBefore("?").lowercase()
                if (sampleClean.endsWith(".mp4") || sampleClean.endsWith(".webm") || sampleClean.endsWith(".mkv")) {
                    media.sample
                } else {
                    media.url
                }
            }
        }
    }

    fun getSourceDisplayName(key: String): String {
        if (key == BooruRepository.SOURCE_ALL || key.equals("all sources", ignoreCase = true)) {
            return com.booru.app.data.Strings.sourceRecommendations(language)
        }
        return BooruRepository.getSourceDisplayName(key, customSources)
    }

    var fullscreenState by mutableStateOf<FullscreenState?>(null)
        private set
    private var fullscreenViewedKey: String? = null
    private var fullscreenOpenCounter = 0L

    fun openFullscreen(list: List<RemoteMedia>, index: Int, fromResults: Boolean = list === results) {
        if (list.isNotEmpty()) {
            val state = FullscreenState(
                list = list,
                index = index.coerceIn(0, list.size - 1),
                isFromResults = fromResults,
                openId = ++fullscreenOpenCounter
            )
            fullscreenState = state
            fullscreenViewedKey = list[state.index].mediaKey
            resolveTagCategories(list[state.index])
            if (state.isFromResults) recordOpenedForRecommendations(list[state.index])
        }
    }

    private val historyMutex = Mutex()
    private var historyGeneration = 0L

    private fun recordHistory(entry: com.booru.app.data.db.HistoryEntity) {
        if (suppressRecording) return
        val generation = historyGeneration
        viewModelScope.launch {
            historyMutex.withLock {
                if (generation != historyGeneration) return@withLock
                try {
                    historyDao.insert(entry)
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    Log.w(TAG, "History write failed", e)
                }
            }
        }
    }

    private var clearingOfflineLibrary = false
    val offlineDownloading: Boolean get() = com.booru.app.data.OfflineDownloader.downloading
    val offlineDone: Int get() = com.booru.app.data.OfflineDownloader.done
    val offlineGoal: Int get() = com.booru.app.data.OfflineDownloader.goal
    val offlineBase: Int get() = com.booru.app.data.OfflineDownloader.base
    val offlinePhase: Int get() = com.booru.app.data.OfflineDownloader.phase
    val offlineBytes: Long get() = com.booru.app.data.OfflineDownloader.bytes
    val offlineError: String? get() = com.booru.app.data.OfflineDownloader.error
    var offlineCount by mutableIntStateOf(200); private set
    var showOfflinePosts by mutableStateOf(false); private set

    fun openOfflinePosts() {
        showOfflinePosts = true
    }

    fun closeOfflinePosts() {
        showOfflinePosts = false
    }

    fun updateOfflineCount(count: Int) {
        offlineCount = count
        viewModelScope.launch { prefs.setOfflineCount(count) }
    }

    fun startOfflineDownload(goal: Int) {
        if (offlineDownloading || clearingOfflineLibrary) return
        val count = goal - com.booru.app.data.OfflineStore.posts.size
        if (count <= 0) return
        val params = snapshotParams(source, query, safeMode)
        val preferOriginal = imageQuality == ImageQuality.ORIGINAL && !isDataSaverActive
        val skipKeys = HashSet(notInterestedKeys)
        com.booru.app.data.OfflineDownloader.start(getApplication(), goal, count, preferOriginal, language) { onFound ->
            val collected = LinkedHashMap<String, RemoteMedia>()
            val seenKeys = HashSet<String>()
            var page = 0
            var hasMoreFeed = true
            var emptyStreak = 0
            var failures = 0
            val deadline = System.currentTimeMillis() + OFFLINE_COLLECT_MS
            while (collected.size < count && hasMoreFeed && page < OFFLINE_MAX_PAGES && System.currentTimeMillis() < deadline) {
                val batch = try {
                    params.fetchFeed(page, seenKeys, null)
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    if (++failures >= 3 || collected.isEmpty()) throw BooruException(describeFailure(e), e)
                    page++
                    continue
                }
                val fresh = batch.items.filter { item ->
                    item.mediaKey !in skipKeys &&
                        item.contentKey !in skipKeys &&
                        item.mediaKey !in seenKeys &&
                        item.contentKey !in seenKeys &&
                        !com.booru.app.data.OfflineStore.contains(item.mediaKey) &&
                        !(params.noAi && com.booru.app.data.AiImageScanner.cachedVerdict(item) == true)
                }
                fresh.forEach {
                    if (collected.putIfAbsent(it.mediaKey, it) == null) {
                        seenKeys.add(it.mediaKey)
                        seenKeys.add(it.contentKey)
                    }
                }
                onFound(collected.size.coerceAtMost(count))
                emptyStreak = if (batch.items.isEmpty()) emptyStreak + 1 else 0
                if (emptyStreak >= 3) break
                hasMoreFeed = batch.hasMore
                page = batch.lastPage + 1
            }
            collected.values.take(count)
        }
    }

    fun cancelOfflineDownload() {
        com.booru.app.data.OfflineDownloader.cancel()
    }

    fun deleteOfflinePosts() {
        if (clearingOfflineLibrary) return
        clearingOfflineLibrary = true
        viewModelScope.launch {
            try {
                com.booru.app.data.OfflineDownloader.stopAndWait()
                com.booru.app.data.OfflineStore.clear()
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                Log.w(TAG, "Offline library deletion failed", e)
                postMessage(com.booru.app.data.Strings.tr(language, "Could not clear offline library", "Не удалось очистить офлайн-библиотеку", "オフラインライブラリを消去できませんでした", "无法清除离线库", "오프라인 보관함을 지우지 못했습니다", "تعذر مسح المكتبة دون اتصال"))
            } finally {
                clearingOfflineLibrary = false
            }
        }
    }

    fun recordViewed(media: RemoteMedia) {
        if (suppressRecording || !viewedForHistory.add(media.mediaKey)) return
        recordHistory(com.booru.app.data.db.HistoryEntity.fromMedia(com.booru.app.data.db.HistoryEntity.KIND_VIEW, media))
    }

    fun clearUsageHistory(onComplete: (Boolean) -> Unit) {
        historyGeneration++
        viewModelScope.launch {
            val cleared = historyMutex.withLock {
                try {
                    historyDao.clear()
                    viewedForHistory.clear()
                    lastRecordedSearch = null
                    true
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    Log.w(TAG, "History deletion failed", e)
                    false
                }
            }
            onComplete(cleared)
        }
    }

    fun topInterests(limit: Int = 12): List<Pair<String, Float>> {
        val cached = recommendationScores
        if (cached.isNotEmpty()) return cached.take(limit)
        return computeRecommendationScores(favoritesList, tagBlacklist, recordedRecTagsMap).take(limit)
    }

    private fun pruneHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                historyDao.deleteOlderThan(System.currentTimeMillis() - HISTORY_RETENTION_MS)
                val excess = historyDao.count() - HISTORY_MAX_ENTRIES
                if (excess > 0) historyDao.deleteOldest(excess)
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
            }
        }
    }

    private fun recordOpenedForRecommendations(media: RemoteMedia) {
        if (suppressRecording || media.tags.isBlank()) return
        if (!viewedForRecommendations.add(media.mediaKey)) return
        viewModelScope.launch { prefs.recordViewedTags(media.tags) }
    }

    private val aiScanJobs = mutableListOf<Job>()
    private var aiScanGeneration = -1L

    private fun scanForAiTraces(items: List<RemoteMedia>, searchGen: Long) {
        if (!noAi || items.isEmpty() || isDataSaverActive) return
        if (searchGen != aiScanGeneration) {
            aiScanJobs.forEach { it.cancel() }
            aiScanJobs.clear()
            aiScanGeneration = searchGen
        }
        aiScanJobs.removeAll { !it.isActive }
        aiScanJobs += viewModelScope.launch {
            com.booru.app.data.AiImageScanner.scan(items) { media ->
                if (searchGen == currentSearchGeneration && noAi) {
                    results = results.filterNot { it.mediaKey == media.mediaKey }
                }
            }
        }
    }

    suspend fun resolveRealbooruScore(media: RemoteMedia): Int? {
        if (media.id.isBlank()) return null
        realbooruScores[media.id]?.let { return it }
        return repo.fetchRealbooruScore(media.id)?.also { score ->
            if (realbooruScores[media.id] != score) {
                realbooruScores = realbooruScores + (media.id to score)
            }
        }
    }

    fun prefetchRealbooruScores(ids: List<String>) {
        val pending = ids.asSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && it !in realbooruScores && realbooruScoreInFlight.add(it) }
            .distinct()
            .toList()
        if (pending.isEmpty()) return
        for (id in pending) {
            viewModelScope.launch {
                try {
                    val score = realbooruScoreSemaphore.withPermit {
                        repo.fetchRealbooruScore(id)
                    }
                    if (score != null && realbooruScores[id] != score) {
                        realbooruScores = realbooruScores + (id to score)
                    }
                } finally {
                    realbooruScoreInFlight.remove(id)
                }
            }
        }
    }

    private fun resolveTagCategories(media: RemoteMedia) {
        if (suppressRecording || media.tagList.isEmpty()) return
        val creds = getCredentials()
        val sourceKey = media.sourceId.ifBlank { media.source }
        viewModelScope.launch {
            if (com.booru.app.data.TagCategoryCache.resolve(media.tagList, sourceKey = sourceKey, credentials = creds)) {
                recalculateRecommendationTags()
            }
        }
    }

    private fun isNotInterested(item: RemoteMedia): Boolean =
        item.mediaKey in notInterestedKeys || item.contentKey in notInterestedKeys

    fun markNotInterested(media: RemoteMedia) {
        val keys = listOf(media.mediaKey, media.contentKey).distinct()
        notInterestedKeys.addAll(keys)
        results = results.filterNot { isNotInterested(it) }
        if (!suppressRecording) {
            viewModelScope.launch {
                try {
                    prefs.addNotInterestedKeys(keys)
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to persist hidden post: ${e.message}", e)
                }
            }
            if (media.tags.isNotBlank()) {
                viewModelScope.launch { prefs.recordNotInterestedTags(media.tags) }
            }
        }
    }

    private fun recordSavedForRecommendations(media: RemoteMedia) {
        if (suppressRecording || media.tags.isBlank()) return
        viewModelScope.launch { prefs.recordSavedTags(media.tags) }
    }

    var activeDownloads by mutableStateOf<Set<String>>(emptySet()); private set
    var isSettingWallpaper by mutableStateOf(false); private set

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    fun postMessage(message: String) {
        _messages.trySend(message)
    }

    private fun toast(message: String) = postMessage(message)

    fun downloadMedia(media: RemoteMedia) {
        val key = media.mediaKey
        if (key in activeDownloads) return
        activeDownloads = activeDownloads + key
        recordSavedForRecommendations(media)
        val allowHistory = !suppressRecording
        val lang = language
        toast(com.booru.app.data.Strings.loadingOriginal(lang))
        viewModelScope.launch {
            try {
                com.booru.app.ui.MediaActionHandler.downloadMedia(getApplication(), media, ImageQuality.ORIGINAL)
                    .onSuccess { filename ->
                        if (allowHistory) {
                            recordHistory(com.booru.app.data.db.HistoryEntity.fromMedia(com.booru.app.data.db.HistoryEntity.KIND_DOWNLOAD, media))
                        }
                        toast("${com.booru.app.data.Strings.downloadSuccess(lang)}: $filename")
                    }
                    .onFailure { e -> toast("${com.booru.app.data.Strings.downloadFailed(lang)}: ${e.message}") }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                toast("${com.booru.app.data.Strings.downloadFailed(lang)}: ${e.message}")
            } finally {
                activeDownloads = activeDownloads - key
            }
        }
    }

    fun applyWallpaper(target: Int, media: RemoteMedia) {
        if (isSettingWallpaper) return
        isSettingWallpaper = true
        recordSavedForRecommendations(media)
        val lang = language
        toast(com.booru.app.data.Strings.settingWallpaper(lang))
        viewModelScope.launch {
            try {
                com.booru.app.ui.MediaActionHandler.applyWallpaper(getApplication(), target, media)
                    .onSuccess { toast(com.booru.app.data.Strings.wallpaperSuccess(lang)) }
                    .onFailure { e -> toast("${com.booru.app.data.Strings.wallpaperFailed(lang)}: ${e.message}") }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                toast("${com.booru.app.data.Strings.wallpaperFailed(lang)}: ${e.message}")
            } finally {
                isSettingWallpaper = false
            }
        }
    }

    fun updateFullscreenMedia(media: RemoteMedia) {
        if (fullscreenState == null) return
        if (fullscreenViewedKey != media.mediaKey) {
            fullscreenViewedKey = media.mediaKey
            resolveTagCategories(media)
        }
    }

    fun closeFullscreen() {
        fullscreenState = null
    }

    companion object {
        private const val TAG = "GalleryViewModel"
        private const val APPEARANCE_PREFS = "booru_appearance"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_PALETTE = "palette"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_APPLIED_NIGHT_MODE = "applied_night_mode"
        private const val SEARCH_DEDUPE_MS = 10 * 60 * 1000L
        private const val OFFLINE_MAX_PAGES = 80
        private const val OFFLINE_COLLECT_MS = 90_000L
        private const val HISTORY_RETENTION_MS = 400L * 24 * 60 * 60 * 1000
        private const val HISTORY_MAX_ENTRIES = 100_000
        private const val SUGGESTION_DEBOUNCE_MS = 220L
        private const val REC_TAGS_PER_PAGE = 4
        private const val REC_ACTIVE_POOL = 24
        private const val REC_MAX_PER_TAG = 6
        private const val REC_TAG_PAGE_LIMIT = 15
        private const val FILTERED_TARGET_COUNT = 24
        private const val EMPTY_FIRST_PAGE_ROUNDS = 2
        private const val REC_SEEN_WINDOW_MS = 3L * 24 * 60 * 60 * 1000
        private const val REC_SEEN_LIMIT = 5000
        private const val FAVORITE_RECENCY_HALF_RANK = 40.0
        private const val FAVORITE_RECENCY_FLOOR = 0.35f
        private const val REC_FAVORITE_SHARE = 0.65f
        private const val FEED_STALE_MS = 60 * 1000L
        private const val RETURN_TO_RECOMMENDATIONS_MS = 15 * 60 * 1000L
        private const val FAVORITE_MEDIA_REMOVE_DELAY_MS = 15_000L
        private const val FAVORITE_PRUNE_GRACE_MS = 10 * 60 * 1000L
        private val TAG_SPLIT_REGEX = Regex("[\\s,]+")
        private val REC_TAG_EXCLUDED_SOURCES = setOf("realbooru")
        private val BUILT_IN_SOURCE_KEYS = mapOf(
            BooruRepository.SOURCE_RULE34 to "rule34",
            BooruRepository.SOURCE_GELBOORU to "gelbooru",
            BooruRepository.SOURCE_SANKAKU to "sankaku",
            BooruRepository.SOURCE_REALBOORU to "realbooru",
            BooruRepository.SOURCE_TBIB to "tbib",
            BooruRepository.SOURCE_YANDE to "yande",
            BooruRepository.SOURCE_KONACHAN to "konachan",
            BooruRepository.SOURCE_SAFEBOORU to "safebooru"
        )

        internal fun computeRecommendationScores(
            favorites: List<RemoteMedia>,
            blacklist: List<String>,
            recorded: Map<String, Float>
        ): List<Pair<String, Float>> {
            val blocked = blacklist.mapTo(HashSet()) { it.lowercase() }
            val favoriteWeights = HashMap<String, Float>()
            val docFreq = HashMap<String, Int>()
            for ((rank, fav) in favorites.withIndex()) {
                val recency = Math.pow(0.5, rank.toDouble() / FAVORITE_RECENCY_HALF_RANK)
                    .toFloat()
                    .coerceAtLeast(FAVORITE_RECENCY_FLOOR)
                val tags = if (fav.tagList.isNotEmpty()) fav.tagList else fav.tags.split(TAG_SPLIT_REGEX)
                val seenInFav = HashSet<String>()
                for (rawTag in tags) {
                    val tag = TagClassifier.normalizeTag(rawTag)
                    if (!TagClassifier.isRecommendationCandidate(tag)) continue
                    if (tag in blocked) continue
                    if (!seenInFav.add(tag)) continue
                    val multiplier = when (TagClassifier.classify(tag).category) {
                        TagCategory.CHARACTER -> 5.0f
                        TagCategory.COPYRIGHT -> 4.0f
                        TagCategory.ARTIST -> 3.5f
                        TagCategory.GENERAL -> 0.8f
                        else -> 0.15f
                    }
                    favoriteWeights[tag] = (favoriteWeights[tag] ?: 0f) + multiplier * recency
                    docFreq[tag] = (docFreq[tag] ?: 0) + 1
                }
            }
            for ((tag, df) in docFreq) {
                val current = favoriteWeights[tag] ?: continue
                val repeatBoost = 1f + kotlin.math.ln(1f + df.toFloat())
                val idfFactor = if (favorites.size >= 8 && df.toFloat() / favorites.size > 0.45f) 0.35f else 1f
                favoriteWeights[tag] = current * repeatBoost * idfFactor
            }
            val behaviorWeights = HashMap<String, Float>()
            for ((tag, rawWeight) in recorded) {
                val clean = TagClassifier.normalizeTag(tag)
                if (!TagClassifier.isRecommendationCandidate(clean)) continue
                if (clean in blocked) continue
                val multiplier = when (TagClassifier.classify(clean).category) {
                    TagCategory.CHARACTER -> 3.0f
                    TagCategory.COPYRIGHT -> 2.5f
                    TagCategory.ARTIST -> 2.5f
                    TagCategory.GENERAL -> 0.7f
                    else -> 0.15f
                }
                val signed = if (rawWeight >= 0f) {
                    kotlin.math.ln(1f + rawWeight) * multiplier
                } else {
                    -kotlin.math.ln(1f - rawWeight) * multiplier
                }
                behaviorWeights[clean] = (behaviorWeights[clean] ?: 0f) + signed
            }
            val favoriteMax = favoriteWeights.values.maxOrNull()?.takeIf { it > 0f }
            val behaviorMax = behaviorWeights.values.maxOfOrNull { kotlin.math.abs(it) }?.takeIf { it > 0f }
            val favoriteShare = when {
                favoriteMax == null -> 0f
                behaviorMax == null -> 1f
                else -> REC_FAVORITE_SHARE
            }
            val combined = HashMap<String, Float>()
            if (favoriteMax != null) {
                for ((tag, w) in favoriteWeights) combined[tag] = w / favoriteMax * favoriteShare
            }
            if (behaviorMax != null) {
                for ((tag, w) in behaviorWeights) combined[tag] = (combined[tag] ?: 0f) + w / behaviorMax * (1f - favoriteShare)
            }
            return combined.entries
                .filter { it.value > 0f }
                .sortedByDescending { it.value }
                .take(60)
                .map { it.key to it.value }
        }

        fun blendRecommendationFeed(
            generalPosts: List<RemoteMedia>,
            tagPosts: List<List<RemoteMedia>>,
            ratio: Float,
            existingKeys: Set<String> = emptySet(),
            maxPerTag: Int = Int.MAX_VALUE
        ): List<RemoteMedia> {
            val nonNullGeneral = generalPosts.filterNot { it.mediaKey in existingKeys || it.contentKey in existingKeys }
            val nonNullTagPosts = tagPosts.map { list ->
                list.filterNot { it.mediaKey in existingKeys || it.contentKey in existingKeys }.take(maxPerTag)
            }

            if (nonNullGeneral.isEmpty() && nonNullTagPosts.all { it.isEmpty() }) return emptyList()
            if (nonNullTagPosts.all { it.isEmpty() }) return nonNullGeneral

            val seen = existingKeys.toMutableSet()
            val recQueue = ArrayDeque<RemoteMedia>()
            val tagQueues = nonNullTagPosts.map { ArrayDeque(it) }

            while (tagQueues.any { it.isNotEmpty() }) {
                for (q in tagQueues) {
                    if (q.isNotEmpty()) {
                        val item = q.removeFirst()
                        if (item.mediaKey !in seen && item.contentKey !in seen) {
                            seen.add(item.mediaKey)
                            seen.add(item.contentKey)
                            recQueue.add(item)
                        }
                    }
                }
            }

            if (nonNullGeneral.isEmpty()) {
                return recQueue.toList()
            }

            val genQueue = ArrayDeque<RemoteMedia>()
            for (item in nonNullGeneral) {
                if (item.mediaKey !in seen && item.contentKey !in seen) {
                    seen.add(item.mediaKey)
                    seen.add(item.contentKey)
                    genQueue.add(item)
                }
            }

            val result = mutableListOf<RemoteMedia>()
            var recAcc = 0f
            val clampedRatio = ratio.coerceIn(0.1f, 0.9f)
            if (recQueue.size >= 6) {
                val maxGeneral = kotlin.math.ceil(recQueue.size * (1f - clampedRatio) / clampedRatio).toInt()
                while (genQueue.size > maxGeneral) genQueue.removeLast()
            }

            while (genQueue.isNotEmpty() || recQueue.isNotEmpty()) {
                recAcc += clampedRatio
                val pickRec = if (recAcc >= 1f && recQueue.isNotEmpty()) {
                    recAcc -= 1f
                    true
                } else if (genQueue.isEmpty()) {
                    true
                } else {
                    false
                }

                val item = if (pickRec && recQueue.isNotEmpty()) {
                    recQueue.removeFirst()
                } else if (genQueue.isNotEmpty()) {
                    genQueue.removeFirst()
                } else if (recQueue.isNotEmpty()) {
                    recQueue.removeFirst()
                } else null

                if (item != null) {
                    result.add(item)
                }
            }

            return result
        }
    }
}

data class FullscreenState(
    val list: List<RemoteMedia>,
    val index: Int,
    val isFromResults: Boolean = false,
    val openId: Long = 0L
)
