package com.booru.app.core.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.booru.app.core.i18n.AppLanguage
import com.booru.app.core.model.ContentType
import com.booru.app.core.model.CustomBooruSource
import com.booru.app.core.model.RemoteMedia
import com.booru.app.core.model.SortOrder
import com.booru.app.core.security.SecureCredentialsStorage
import com.booru.app.core.tags.TagCategory
import com.booru.app.core.tags.TagClassifier
import com.booru.app.core.ui.theme.AppPalette
import com.booru.app.core.ui.theme.ThemeMode
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import org.json.JSONArray
import org.json.JSONObject

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "booru_settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

enum class ImageQuality(val code: String) {
    ORIGINAL("original"),
    SAMPLE("sample"),
    SAVER("saver")
}

class BooruPreferences(private val context: Context) {

    private val safeData: Flow<Preferences> = context.dataStore.data
        .retryWhen { cause, attempt ->
            (cause is IOException && attempt < 3).also { if (it) delay(200L * (attempt + 1)) }
        }
        .catch { e ->
            if (e is IOException) emit(emptyPreferences()) else throw e
        }

    private fun <T> read(transform: suspend (Preferences) -> T): Flow<T> =
        safeData.map(transform).distinctUntilChanged().flowOn(Dispatchers.Default)

    companion object {
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_COLOR_PALETTE = stringPreferencesKey("color_palette")
        val KEY_SAFE_MODE = booleanPreferencesKey("safe_mode")
        val KEY_EXCLUDE_SAFE = booleanPreferencesKey("exclude_safe")
        val KEY_NO_AI = booleanPreferencesKey("no_ai_filter")
        val KEY_NO_FURRY = booleanPreferencesKey("no_furry_filter")
        val KEY_SORT_ORDER = stringPreferencesKey("sort_order")
        val KEY_MIN_SCORE = intPreferencesKey("min_score")
        val KEY_CONTENT_TYPES = stringSetPreferencesKey("content_types")
        val KEY_DATA_SAVER_MOBILE = booleanPreferencesKey("data_saver_mobile")
        val KEY_OFFLINE_COUNT = intPreferencesKey("offline_count")
        val KEY_LANGUAGE = stringPreferencesKey("app_language")
        val KEY_SEARCH_HISTORY = stringSetPreferencesKey("search_history")
        val KEY_SEARCH_HISTORY_JSON = stringPreferencesKey("search_history_json")
        val KEY_FAVORITES_JSON = stringPreferencesKey("favorites_json")

        private val KEY_RULE34_USER_ID = stringPreferencesKey("rule34_user_id")
        private val KEY_RULE34_API_KEY = stringPreferencesKey("rule34_api_key")
        private val KEY_GELBOORU_USER_ID = stringPreferencesKey("gelbooru_user_id")
        private val KEY_GELBOORU_API_KEY = stringPreferencesKey("gelbooru_api_key")
        val KEY_TAG_BLACKLIST = stringSetPreferencesKey("tag_blacklist")
        val KEY_IGNORED_UPDATE_VERSION = stringPreferencesKey("ignored_update_version")

        val KEY_IMAGE_QUALITY = stringPreferencesKey("image_quality")
        val KEY_CUSTOM_SOURCES = stringPreferencesKey("custom_sources")
        val KEY_RECOMMENDATION_TAGS = stringPreferencesKey("recommendation_tags")
        val KEY_RECOMMENDATION_RATIO = floatPreferencesKey("recommendation_ratio")
        val KEY_RECOMMENDATION_DECAYED_AT = longPreferencesKey("recommendation_decayed_at")

        private const val INTEREST_HALF_LIFE_MS = 21L * 24 * 60 * 60 * 1000
        private const val INTEREST_MIN_WEIGHT = 0.3f
        private const val INTEREST_MAX_WEIGHT = 80f
        private const val INTEREST_MIN_NEGATIVE = -40f
        private const val INTEREST_MAX_TAGS = 150
        val KEY_BIOMETRIC_LOCK_ENABLED = booleanPreferencesKey("biometric_lock_enabled")
        val KEY_BIOMETRIC_LOCK_TIMEOUT_MIN = intPreferencesKey("biometric_lock_timeout_min")
        val KEY_FAVORITE_FOLDERS_JSON = stringPreferencesKey("favorite_folders_json")
        val KEY_CUSTOM_FOLDERS = stringSetPreferencesKey("custom_folders")
        val KEY_GRID_COLUMNS_COUNT = intPreferencesKey("grid_columns_count")
        val KEY_DISABLED_SOURCES = stringSetPreferencesKey("disabled_sources")
        val KEY_NOT_INTERESTED = stringPreferencesKey("not_interested_keys")
        val KEY_RECENT_REC_SHOWN = stringPreferencesKey("recent_rec_shown_keys")
        private const val NOT_INTERESTED_MAX = 3000
        private const val RECENT_REC_SHOWN_MAX = 240
        private val DEFAULT_DISABLED_SOURCES = setOf("tbib")
        private val TAG_SPLIT = Regex("[\\s,]+")
    }

    val themeMode: Flow<ThemeMode> = read { prefs ->
        when (prefs[KEY_THEME_MODE]) {
            "dark" -> ThemeMode.DARK
            "light" -> ThemeMode.LIGHT
            else -> ThemeMode.SYSTEM
        }
    }

    val palette: Flow<AppPalette> = read { prefs ->
        val code = prefs[KEY_COLOR_PALETTE] ?: "monet"
        AppPalette.entries.find { it.code == code } ?: AppPalette.MONET
    }

    val safeMode: Flow<Boolean> = read { prefs ->
        prefs[KEY_SAFE_MODE] ?: false
    }

    val excludeSafe: Flow<Boolean> = read { prefs ->
        prefs[KEY_EXCLUDE_SAFE] ?: false
    }

    val noAiFilter: Flow<Boolean> = read { prefs ->
        prefs[KEY_NO_AI] ?: false
    }

    val noFurryFilter: Flow<Boolean> = read { prefs ->
        prefs[KEY_NO_FURRY] ?: false
    }

    suspend fun setNoFurryFilter(enabled: Boolean) {
        context.dataStore.edit { it[KEY_NO_FURRY] = enabled }
    }

    val sortOrder: Flow<com.booru.app.core.model.SortOrder> = read { prefs ->
        com.booru.app.core.model.SortOrder.entries.find { it.name == prefs[KEY_SORT_ORDER] } ?: com.booru.app.core.model.SortOrder.NEWEST
    }

    suspend fun setSortOrder(order: com.booru.app.core.model.SortOrder) {
        context.dataStore.edit { it[KEY_SORT_ORDER] = order.name }
    }

    val minScore: Flow<Int> = read { prefs ->
        (prefs[KEY_MIN_SCORE] ?: 0).coerceIn(0, 100_000)
    }

    suspend fun setMinScore(score: Int) {
        context.dataStore.edit { it[KEY_MIN_SCORE] = score.coerceIn(0, 100_000) }
    }

    val contentTypes: Flow<Set<com.booru.app.core.model.ContentType>> = read { prefs ->
        prefs[KEY_CONTENT_TYPES].orEmpty().mapNotNullTo(HashSet()) { name -> com.booru.app.core.model.ContentType.entries.find { it.name == name } }
    }

    suspend fun setContentTypes(types: Set<com.booru.app.core.model.ContentType>) {
        context.dataStore.edit { it[KEY_CONTENT_TYPES] = types.mapTo(HashSet()) { type -> type.name } }
    }

    val offlineCount: Flow<Int> = read { prefs ->
        prefs[KEY_OFFLINE_COUNT] ?: 200
    }

    suspend fun setOfflineCount(count: Int) {
        context.dataStore.edit { it[KEY_OFFLINE_COUNT] = count }
    }

    val dataSaverOnMobile: Flow<Boolean> = read { prefs ->
        prefs[KEY_DATA_SAVER_MOBILE] ?: false
    }

    val language: Flow<AppLanguage> = read { prefs ->
        val code = prefs[KEY_LANGUAGE] ?: AppLanguage.ENGLISH.code
        AppLanguage.entries.find { it.code == code } ?: AppLanguage.ENGLISH
    }

    val searchHistory: Flow<List<String>> = read { prefs ->
        val jsonStr = prefs[KEY_SEARCH_HISTORY_JSON]
        if (!jsonStr.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(jsonStr)
                (0 until arr.length()).mapNotNull { i -> arr.optString(i).takeIf { it.isNotBlank() } }
            }.getOrDefault(emptyList())
        } else {
            prefs[KEY_SEARCH_HISTORY]?.toList() ?: emptyList()
        }
    }

    val recommendationTags: Flow<Map<String, Float>> = read { prefs ->
        parseInterestMap(prefs[KEY_RECOMMENDATION_TAGS]).filterKeys { TagClassifier.isRecommendationCandidate(it) }
    }

    private fun parseInterestMap(jsonStr: String?): MutableMap<String, Float> {
        val map = mutableMapOf<String, Float>()
        if (jsonStr.isNullOrBlank()) return map
        try {
            val obj = JSONObject(jsonStr)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val tag = TagClassifier.normalizeTag(k)
                if (tag.isBlank()) continue
                val raw = obj.optDouble(k, 0.0).toFloat()
                if (!raw.isFinite()) continue
                map[tag] = (map[tag] ?: 0f) + raw
            }
        } catch (_: Exception) {
        }
        return map
    }

    val tagBlacklist: Flow<List<String>> = read { prefs ->
        prefs[KEY_TAG_BLACKLIST]?.toList() ?: emptyList()
    }

    val ignoredUpdateVersion: Flow<String?> = read { prefs ->
        prefs[KEY_IGNORED_UPDATE_VERSION]
    }

    val imageQuality: Flow<ImageQuality> = read { prefs ->
        when (prefs[KEY_IMAGE_QUALITY]) {
            "original" -> ImageQuality.ORIGINAL
            "saver"    -> ImageQuality.SAVER
            else       -> ImageQuality.SAMPLE
        }
    }

    val customSources: Flow<List<CustomBooruSource>> = read { prefs ->
        val jsonStr = prefs[KEY_CUSTOM_SOURCES] ?: ""
        if (jsonStr.isBlank()) emptyList()
        else {
            runCatching {
                val arr = JSONArray(jsonStr)
                (0 until arr.length()).mapNotNull { i ->
                    arr.optJSONObject(i)?.let { CustomBooruSource.fromJson(it) }
                }
            }.getOrDefault(emptyList())
        }
    }

    val favorites: Flow<List<RemoteMedia>> = read { prefs ->
        val jsonStr = prefs[KEY_FAVORITES_JSON] ?: ""
        if (jsonStr.isBlank()) emptyList()
        else deserializeFavorites(jsonStr)
    }

    val recommendationRatio: Flow<Float> = read { prefs ->
        prefs[KEY_RECOMMENDATION_RATIO] ?: 0.5f
    }

    val biometricLockEnabled: Flow<Boolean> = read { prefs ->
        prefs[KEY_BIOMETRIC_LOCK_ENABLED] ?: false
    }

    val biometricLockTimeoutMin: Flow<Int> = read { prefs ->
        prefs[KEY_BIOMETRIC_LOCK_TIMEOUT_MIN] ?: 0
    }

    val favoriteFolders: Flow<Map<String, String>> = read { prefs ->
        val jsonStr = prefs[KEY_FAVORITE_FOLDERS_JSON] ?: ""
        if (jsonStr.isBlank()) emptyMap()
        else {
            runCatching {
                val obj = JSONObject(jsonStr)
                val map = mutableMapOf<String, String>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    map[k] = obj.optString(k, "")
                }
                map
            }.getOrDefault(emptyMap())
        }
    }

    val customFolders: Flow<Set<String>> = read { prefs ->
        prefs[KEY_CUSTOM_FOLDERS] ?: emptySet()
    }

    val gridColumnsCount: Flow<Int> = read { prefs ->
        (prefs[KEY_GRID_COLUMNS_COUNT] ?: 0).coerceIn(0, 3)
    }

    suspend fun saveCustomSources(sources: List<CustomBooruSource>) {
        val arr = JSONArray()
        sources.forEach { arr.put(it.toJson()) }
        context.dataStore.edit { it[KEY_CUSTOM_SOURCES] = arr.toString() }
    }

    suspend fun setIgnoredUpdateVersion(version: String) {
        context.dataStore.edit { it[KEY_IGNORED_UPDATE_VERSION] = version }
    }

    val disabledSources: Flow<Set<String>> = read { prefs ->
        prefs[KEY_DISABLED_SOURCES] ?: DEFAULT_DISABLED_SOURCES
    }

    val notInterestedKeys: Flow<List<String>> = read { prefs ->
        parseStringArray(prefs[KEY_NOT_INTERESTED])
    }

    suspend fun addNotInterestedKeys(keys: List<String>) {
        val clean = keys.filter { it.isNotBlank() }.distinct()
        if (clean.isEmpty()) return
        context.dataStore.edit { prefs ->
            val updated = (parseStringArray(prefs[KEY_NOT_INTERESTED]).filterNot { it in clean } + clean)
                .takeLast(NOT_INTERESTED_MAX)
            prefs[KEY_NOT_INTERESTED] = JSONArray(updated).toString()
        }
    }

    suspend fun clearNotInterestedKeys() {
        context.dataStore.edit { it.remove(KEY_NOT_INTERESTED) }
    }

    val recentRecShownKeys: Flow<List<String>> = read { prefs ->
        parseStringArray(prefs[KEY_RECENT_REC_SHOWN])
    }

    suspend fun addRecentRecShownKeys(keys: List<String>) {
        val clean = keys.filter { it.isNotBlank() }.distinct()
        if (clean.isEmpty()) return
        context.dataStore.edit { prefs ->
            val updated = (parseStringArray(prefs[KEY_RECENT_REC_SHOWN]).filterNot { it in clean } + clean)
                .takeLast(RECENT_REC_SHOWN_MAX)
            prefs[KEY_RECENT_REC_SHOWN] = JSONArray(updated).toString()
        }
    }

    private fun parseStringArray(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { i -> arr.optString(i).takeIf { it.isNotBlank() } }
        }.getOrDefault(emptyList())
    }

    suspend fun setDisabledSources(keys: Set<String>) {
        context.dataStore.edit { it[KEY_DISABLED_SOURCES] = keys }
    }

    suspend fun setImageQuality(quality: ImageQuality) {
        context.dataStore.edit { it[KEY_IMAGE_QUALITY] = quality.code }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[KEY_THEME_MODE] = mode.code }
    }

    suspend fun setPalette(palette: AppPalette) {
        context.dataStore.edit { it[KEY_COLOR_PALETTE] = palette.code }
    }

    suspend fun setSafeMode(enabled: Boolean) {
        context.dataStore.edit {
            it[KEY_SAFE_MODE] = enabled
            if (enabled) {
                it[KEY_EXCLUDE_SAFE] = false
            }
        }
    }

    suspend fun setExcludeSafe(enabled: Boolean) {
        context.dataStore.edit {
            it[KEY_EXCLUDE_SAFE] = enabled
            if (enabled) {
                it[KEY_SAFE_MODE] = false
            }
        }
    }

    suspend fun setNoAiFilter(enabled: Boolean) {
        context.dataStore.edit { it[KEY_NO_AI] = enabled }
    }

    suspend fun setDataSaverOnMobile(enabled: Boolean) {
        context.dataStore.edit { it[KEY_DATA_SAVER_MOBILE] = enabled }
    }

    suspend fun setLanguage(lang: AppLanguage) {
        context.dataStore.edit { it[KEY_LANGUAGE] = lang.code }
    }

    suspend fun clearLegacyFavorites() {
        context.dataStore.edit { it.remove(KEY_FAVORITES_JSON) }
    }

    suspend fun setAllFilters(
        safeMode: Boolean,
        excludeSafe: Boolean,
        noAi: Boolean,
        noFurry: Boolean,
        sortOrder: SortOrder,
        contentTypes: Set<ContentType>,
        minScore: Int = 0
    ) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SAFE_MODE] = safeMode
            prefs[KEY_EXCLUDE_SAFE] = excludeSafe
            prefs[KEY_NO_AI] = noAi
            prefs[KEY_NO_FURRY] = noFurry
            prefs[KEY_SORT_ORDER] = sortOrder.name
            prefs[KEY_CONTENT_TYPES] = contentTypes.map { it.name }.toSet()
            prefs[KEY_MIN_SCORE] = minScore.coerceIn(0, 100_000)
        }
    }

    suspend fun migrateLegacyCredentialsAndCustomSources(secureStorage: SecureCredentialsStorage) =
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            if (!secureStorage.isSecureStorageAvailable) {
                return@withContext
            }

            fun JSONObject.optSafeString(key: String): String =
                if (isNull(key)) "" else optString(key, "").trim()

            context.dataStore.edit { prefs ->
                val r34Uid = prefs[KEY_RULE34_USER_ID]?.trim()
                val r34Key = prefs[KEY_RULE34_API_KEY]?.trim()
                if (!r34Uid.isNullOrBlank() || !r34Key.isNullOrBlank()) {
                    var r34Migrated = true
                    if (!r34Uid.isNullOrBlank()) {
                        val existing = secureStorage.getRule34UserId()
                        val writeOk = if (existing.isNotBlank()) true else secureStorage.setRule34UserId(r34Uid)
                        if (!writeOk) r34Migrated = false
                    }
                    if (!r34Key.isNullOrBlank()) {
                        val existing = secureStorage.getRule34ApiKey()
                        val writeOk = if (existing.isNotBlank()) true else secureStorage.setRule34ApiKey(r34Key)
                        if (!writeOk) r34Migrated = false
                    }
                    if (r34Migrated) {
                        prefs.remove(KEY_RULE34_USER_ID)
                        prefs.remove(KEY_RULE34_API_KEY)
                    }
                }

                val gelUid = prefs[KEY_GELBOORU_USER_ID]?.trim()
                val gelKey = prefs[KEY_GELBOORU_API_KEY]?.trim()
                if (!gelUid.isNullOrBlank() || !gelKey.isNullOrBlank()) {
                    var gelMigrated = true
                    if (!gelUid.isNullOrBlank()) {
                        val existing = secureStorage.getGelbooruUserId()
                        val writeOk = if (existing.isNotBlank()) true else secureStorage.setGelbooruUserId(gelUid)
                        if (!writeOk) gelMigrated = false
                    }
                    if (!gelKey.isNullOrBlank()) {
                        val existing = secureStorage.getGelbooruApiKey()
                        val writeOk = if (existing.isNotBlank()) true else secureStorage.setGelbooruApiKey(gelKey)
                        if (!writeOk) gelMigrated = false
                    }
                    if (gelMigrated) {
                        prefs.remove(KEY_GELBOORU_USER_ID)
                        prefs.remove(KEY_GELBOORU_API_KEY)
                    }
                }

                val rawCustom = prefs[KEY_CUSTOM_SOURCES] ?: ""
                if (rawCustom.isNotBlank()) {
                    try {
                        val arr = JSONArray(rawCustom)
                        var rewritten = false
                        val cleanArr = JSONArray()
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val parsed = CustomBooruSource.fromJson(obj) ?: continue
                            val legacyKey = obj.optSafeString("apiKey")
                                .ifBlank { obj.optSafeString("password") }
                                .ifBlank { obj.optSafeString("token") }
                            val legacyUid = obj.optSafeString("userId")
                                .ifBlank { obj.optSafeString("login") }
                            var canStrip = true
                            if (legacyKey.isNotBlank()) {
                                val existing = secureStorage.getCustomApiKey(parsed.id)
                                val writeOk = if (existing.isNotBlank()) true else secureStorage.setCustomApiKey(parsed.id, legacyKey)
                                if (!writeOk) canStrip = false
                            }
                            if (legacyUid.isNotBlank()) {
                                val existing = secureStorage.getCustomUserId(parsed.id)
                                val writeOk = if (existing.isNotBlank()) true else secureStorage.setCustomUserId(parsed.id, legacyUid)
                                if (!writeOk) canStrip = false
                            }
                            if (canStrip && (legacyKey.isNotBlank() || legacyUid.isNotBlank())) {
                                rewritten = true
                                cleanArr.put(parsed.toJson())
                            } else if (canStrip) {
                                cleanArr.put(parsed.toJson())
                            } else {
                                cleanArr.put(obj)
                            }
                        }
                        if (rewritten) {
                            prefs[KEY_CUSTOM_SOURCES] = cleanArr.toString()
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        }

    suspend fun saveSearchQuery(query: String) {
        val clean = query.trim()
        if (clean.isBlank()) return
        context.dataStore.edit { prefs ->
            val existingList = mutableListOf<String>()
            val jsonStr = prefs[KEY_SEARCH_HISTORY_JSON]
            if (!jsonStr.isNullOrBlank()) {
                try {
                    val arr = JSONArray(jsonStr)
                    for (i in 0 until arr.length()) {
                        val item = arr.optString(i)
                        if (item.isNotBlank()) existingList.add(item)
                    }
                } catch (_: Exception) {
                }
            } else {
                prefs[KEY_SEARCH_HISTORY]?.let { existingList.addAll(it) }
            }
            existingList.removeAll { it.equals(clean, ignoreCase = true) }
            val updated = mutableListOf(clean)
            updated.addAll(existingList.take(19))
            val arr = JSONArray()
            updated.forEach { arr.put(it) }
            prefs[KEY_SEARCH_HISTORY_JSON] = arr.toString()
            prefs.remove(KEY_SEARCH_HISTORY)
        }
    }

    suspend fun removeSearchQuery(query: String) {
        val clean = query.trim()
        if (clean.isBlank()) return
        context.dataStore.edit { prefs ->
            val existingList = mutableListOf<String>()
            val jsonStr = prefs[KEY_SEARCH_HISTORY_JSON]
            if (!jsonStr.isNullOrBlank()) {
                try {
                    val arr = JSONArray(jsonStr)
                    for (i in 0 until arr.length()) {
                        val item = arr.optString(i)
                        if (item.isNotBlank()) existingList.add(item)
                    }
                } catch (_: Exception) {
                }
            } else {
                prefs[KEY_SEARCH_HISTORY]?.let { existingList.addAll(it) }
            }
            existingList.removeAll { it.equals(clean, ignoreCase = true) }
            val arr = JSONArray()
            existingList.forEach { arr.put(it) }
            prefs[KEY_SEARCH_HISTORY_JSON] = arr.toString()
            prefs.remove(KEY_SEARCH_HISTORY)
        }
    }

    suspend fun clearSearchHistory() {
        context.dataStore.edit {
            it.remove(KEY_SEARCH_HISTORY_JSON)
            it.remove(KEY_SEARCH_HISTORY)
        }
    }

    suspend fun recordSearchTags(tags: List<String>) = recordInterest(tags, weight = 2f)

    suspend fun recordFavoriteTags(mediaTags: String) = recordInterest(splitTags(mediaTags), weight = 4f, generalFactor = 0.25f)

    suspend fun recordViewedTags(mediaTags: String) = recordInterest(splitTags(mediaTags), weight = 1f, generalFactor = 0.4f)

    suspend fun recordSavedTags(mediaTags: String) = recordInterest(splitTags(mediaTags), weight = 3f, generalFactor = 0.6f)

    suspend fun recordNotInterestedTags(mediaTags: String) = recordInterest(splitTags(mediaTags), weight = -5f, generalFactor = 0.25f)

    private fun splitTags(mediaTags: String): List<String> =
        if (mediaTags.isBlank()) emptyList() else mediaTags.split(TAG_SPLIT)

    private suspend fun recordInterest(tags: List<String>, weight: Float, generalFactor: Float = 1f) {
        if (tags.isEmpty()) return
        context.dataStore.edit { prefs ->
            val blacklist = prefs[KEY_TAG_BLACKLIST] ?: emptySet()
            val candidates = tags.map { TagClassifier.normalizeTag(it) }
                .filter { TagClassifier.isRecommendationCandidate(it) && !blacklist.contains(it) }
                .toSet()
            if (candidates.isEmpty()) return@edit

            val now = System.currentTimeMillis()
            val map = parseInterestMap(prefs[KEY_RECOMMENDATION_TAGS])
            val decayedAt = prefs[KEY_RECOMMENDATION_DECAYED_AT] ?: now
            val elapsed = (now - decayedAt).coerceAtLeast(0L)
            if (elapsed > 0L) {
                val factor = Math.pow(0.5, elapsed.toDouble() / INTEREST_HALF_LIFE_MS).toFloat()
                for (k in map.keys.toList()) map[k] = map.getValue(k) * factor
            }

            for (tag in candidates) {
                val scaled = if (TagClassifier.classify(tag).category == TagCategory.GENERAL) weight * generalFactor else weight
                map[tag] = ((map[tag] ?: 0f) + scaled).coerceIn(INTEREST_MIN_NEGATIVE, INTEREST_MAX_WEIGHT)
            }

            val newObj = JSONObject()
            map.entries
                .filter { kotlin.math.abs(it.value) >= INTEREST_MIN_WEIGHT && !blacklist.contains(it.key) && TagClassifier.isRecommendationCandidate(it.key) }
                .sortedByDescending { kotlin.math.abs(it.value) }
                .take(INTEREST_MAX_TAGS)
                .forEach { newObj.put(it.key, Math.round(it.value * 100) / 100.0) }
            prefs[KEY_RECOMMENDATION_TAGS] = newObj.toString()
            prefs[KEY_RECOMMENDATION_DECAYED_AT] = now
        }
    }

    suspend fun setRecommendationRatio(ratio: Float) {
        context.dataStore.edit { it[KEY_RECOMMENDATION_RATIO] = ratio.coerceIn(0f, 1f) }
    }

    suspend fun setBiometricLockEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_BIOMETRIC_LOCK_ENABLED] = enabled }
    }

    suspend fun setBiometricLockTimeoutMin(minutes: Int) {
        context.dataStore.edit { it[KEY_BIOMETRIC_LOCK_TIMEOUT_MIN] = minutes.coerceAtLeast(0) }
    }

    suspend fun setMediaFolder(mediaKey: String, folderName: String?) {
        context.dataStore.edit { prefs ->
            val jsonStr = prefs[KEY_FAVORITE_FOLDERS_JSON] ?: ""
            val map = mutableMapOf<String, String>()
            if (jsonStr.isNotBlank()) {
                try {
                    val obj = JSONObject(jsonStr)
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (!obj.isNull(k)) {
                            val v = obj.optString(k, "")
                            if (v.isNotBlank()) map[k] = v
                        }
                    }
                } catch (_: Exception) {
                }
            }
            val trimmed = folderName?.trim().orEmpty()
            if (trimmed.isBlank()) {
                map.remove(mediaKey)
            } else {
                map[mediaKey] = trimmed
            }
            val newObj = JSONObject()
            map.forEach { (k, v) -> newObj.put(k, v) }
            prefs[KEY_FAVORITE_FOLDERS_JSON] = newObj.toString()
        }
    }

    suspend fun clearFavoriteFolders() {
        context.dataStore.edit { it.remove(KEY_FAVORITE_FOLDERS_JSON) }
    }

    suspend fun addCustomFolder(folderName: String) {
        val clean = folderName.trim()
        if (clean.isBlank() || clean.equals("Все", ignoreCase = true) || clean.equals("All", ignoreCase = true)) return
        context.dataStore.edit { prefs ->
            val set = prefs[KEY_CUSTOM_FOLDERS]?.toMutableSet() ?: mutableSetOf()
            set.add(clean)
            prefs[KEY_CUSTOM_FOLDERS] = set
        }
    }

    suspend fun removeCustomFolder(folderName: String) {
        val clean = folderName.trim()
        context.dataStore.edit { prefs ->
            val set = prefs[KEY_CUSTOM_FOLDERS]?.toMutableSet() ?: mutableSetOf()
            set.remove(clean)
            prefs[KEY_CUSTOM_FOLDERS] = set
            val jsonStr = prefs[KEY_FAVORITE_FOLDERS_JSON] ?: ""
            if (jsonStr.isNotBlank()) {
                try {
                    val obj = JSONObject(jsonStr)
                    val newObj = JSONObject()
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = if (obj.isNull(k)) "" else obj.optString(k, "")
                        if (v.isNotBlank() && v != clean) newObj.put(k, v)
                    }
                    prefs[KEY_FAVORITE_FOLDERS_JSON] = newObj.toString()
                } catch (_: Exception) {
                }
            }
        }
    }

    suspend fun setGridColumnsCount(cols: Int) {
        context.dataStore.edit { it[KEY_GRID_COLUMNS_COUNT] = cols.coerceIn(0, 3) }
    }

    suspend fun clearRecommendationData() {
        context.dataStore.edit {
            it.remove(KEY_RECOMMENDATION_TAGS)
            it.remove(KEY_RECOMMENDATION_DECAYED_AT)
            it.remove(KEY_RECENT_REC_SHOWN)
        }
    }

    suspend fun addTagToBlacklist(tag: String) {
        val clean = tag.trim().lowercase()
        if (clean.isBlank()) return
        context.dataStore.edit { prefs ->
            val current = prefs[KEY_TAG_BLACKLIST]?.toMutableSet() ?: mutableSetOf()
            current.add(clean)
            prefs[KEY_TAG_BLACKLIST] = current
        }
    }

    suspend fun removeTagFromBlacklist(tag: String) {
        val clean = tag.trim().lowercase()
        if (clean.isBlank()) return
        context.dataStore.edit { prefs ->
            val current = prefs[KEY_TAG_BLACKLIST]?.toMutableSet() ?: return@edit
            current.remove(clean)
            prefs[KEY_TAG_BLACKLIST] = current
        }
    }

    suspend fun clearTagBlacklist() {
        context.dataStore.edit { it.remove(KEY_TAG_BLACKLIST) }
    }

    private fun deserializeFavorites(json: String): List<RemoteMedia> {
        return runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                fun JSONObject.optNonNull(key: String, default: String = ""): String =
                    if (isNull(key)) default else optString(key, default)
                RemoteMedia(
                    id = obj.optNonNull("id"),
                    url = obj.optNonNull("url"),
                    preview = obj.optNonNull("preview"),
                    sample = obj.optNonNull("sample"),
                    tags = obj.optNonNull("tags"),
                    score = obj.optInt("score", 0),
                    source = obj.optNonNull("source"),
                    rating = obj.optNonNull("rating", "u"),
                    width = obj.optInt("width", 0),
                    height = obj.optInt("height", 0)
                )
            }
        }.getOrDefault(emptyList())
    }

    private val keyIncognito = booleanPreferencesKey("incognito_mode")

    val incognitoFlow: Flow<Boolean> = read { prefs ->
        prefs[keyIncognito] ?: false
    }

    suspend fun setIncognito(enabled: Boolean) {
        context.dataStore.edit { it[keyIncognito] = enabled }
    }
}
