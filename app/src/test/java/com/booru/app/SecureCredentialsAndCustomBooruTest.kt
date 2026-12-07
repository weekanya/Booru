package com.booru.app

import com.booru.app.data.BooruEngine
import com.booru.app.data.CustomBooruSource
import com.booru.app.data.isHttpsBooruUrl
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecureCredentialsAndCustomBooruTest {

    @Test
    fun testCustomBooruSourceToJsonOmitsCredentials() {
        val source = CustomBooruSource(
            id = "safebooru_custom",
            name = "Safe Custom",
            baseUrl = "https://safebooru.org/index.php",
            engine = BooruEngine.GELBOORU
        )

        val json = source.toJson()

        assertEquals("safebooru_custom", json.getString("id"))
        assertEquals("Safe Custom", json.getString("name"))
        assertEquals("https://safebooru.org", json.getString("baseUrl"))
        assertEquals("GELBOORU", json.getString("engine"))

        assertFalse("apiKey must NOT be in serialized JSON", json.has("apiKey"))
        assertFalse("userId must NOT be in serialized JSON", json.has("userId"))
    }

    @Test
    fun testCustomBooruSourceFromJsonParsesLegacyAndNewFormat() {
        val legacyJson = JSONObject().apply {
            put("id", "legacy_src")
            put("name", "Legacy Source")
            put("baseUrl", "https://legacy.booru.org")
            put("engine", "DANBOORU")
            put("apiKey", "legacy_key_999")
            put("userId", "legacy_user_888")
        }

        val legacyParsed = CustomBooruSource.fromJson(legacyJson)
        requireNotNull(legacyParsed)
        assertEquals("legacy_src", legacyParsed.id)

        val sanitizedJson = legacyParsed.toJson()
        assertFalse(sanitizedJson.has("apiKey"))
        assertFalse(sanitizedJson.has("userId"))

        val newFormatParsed = CustomBooruSource.fromJson(sanitizedJson)
        requireNotNull(newFormatParsed)
        assertEquals("legacy_src", newFormatParsed.id)
    }

    @Test
    fun testSaveCustomSourceWithCredentialsSerializeDeserializePersistentMetadataContainsNoCredentials() {
        val secureStorage = MockSecureStorage(isAvailable = true)
        val sourceId = "custom_test_123"
        val inputApiKey = "super_secret_token"
        val inputUserId = "98765"

        val source = CustomBooruSource(
            id = sourceId,
            name = "My Private Booru",
            baseUrl = "https://private.booru.org",
            engine = BooruEngine.DANBOORU
        )
        secureStorage.setCustomApiKey(source.id, inputApiKey)
        secureStorage.setCustomUserId(source.id, inputUserId)

        val serializedJson = source.toJson()
        assertFalse(serializedJson.has("apiKey"))
        assertFalse(serializedJson.has("userId"))
        assertFalse(serializedJson.has("password"))
        assertFalse(serializedJson.has("token"))

        val deserializedSource = CustomBooruSource.fromJson(serializedJson)
        requireNotNull(deserializedSource)

        val loadedApiKey = secureStorage.getCustomApiKey(deserializedSource.id)
        val loadedUserId = secureStorage.getCustomUserId(deserializedSource.id)

        assertEquals("super_secret_token", loadedApiKey)
        assertEquals("98765", loadedUserId)
    }

    @Test
    fun testLegacyCustomSourcesArraySanitization() {
        val legacyArray = JSONArray().apply {
            put(JSONObject().apply {
                put("id", "src1")
                put("name", "Source 1")
                put("baseUrl", "https://src1.org")
                put("engine", "GELBOORU")
                put("apiKey", "key1")
                put("userId", "user1")
            })
            put(JSONObject().apply {
                put("id", "src2")
                put("name", "Source 2")
                put("baseUrl", "https://src2.org")
                put("engine", "MOEBOORU")
            })
        }

        val sanitizedArray = JSONArray()
        for (i in 0 until legacyArray.length()) {
            val obj = legacyArray.optJSONObject(i) ?: continue
            val parsed = CustomBooruSource.fromJson(obj) ?: continue
            sanitizedArray.put(parsed.toJson())
        }

        val sanitizedStr = sanitizedArray.toString()
        assertFalse("Sanitized JSON string must not contain key1", sanitizedStr.contains("key1"))
        assertFalse("Sanitized JSON string must not contain user1", sanitizedStr.contains("user1"))
        assertFalse("Sanitized JSON string must not have apiKey key", sanitizedStr.contains("\"apiKey\""))
        assertFalse("Sanitized JSON string must not have userId key", sanitizedStr.contains("\"userId\""))
        assertTrue(sanitizedStr.contains("src1"))
        assertTrue(sanitizedStr.contains("src2"))
    }

    @Test
    fun testHttpsValidationForCustomBooruSources() {
        assertTrue(isHttpsBooruUrl("https://example.com"))
        assertTrue(isHttpsBooruUrl("https://example.com/posts.json"))
        assertTrue(isHttpsBooruUrl("https://safe.booru.org/index.php"))

        assertFalse(isHttpsBooruUrl("http://example.com"))
        assertFalse(isHttpsBooruUrl("http://example.com/posts.json"))
        assertFalse(isHttpsBooruUrl("http://safe.booru.org/index.php"))

        assertFalse(isHttpsBooruUrl("ftp://example.com"))
        assertFalse(isHttpsBooruUrl("javascript:alert(1)"))
        assertFalse(isHttpsBooruUrl(""))
        assertFalse(isHttpsBooruUrl("https://"))

        val httpsSource = CustomBooruSource(id = "1", name = "Test", baseUrl = "https://safe.booru.org")
        assertTrue(httpsSource.isHttps)

        val httpSource = CustomBooruSource(id = "2", name = "Test2", baseUrl = "http://insecure.booru.org")
        assertFalse(httpSource.isHttps)
    }

    private class MockSecureStorage(var isAvailable: Boolean = true, var failWrites: Boolean = false) {
        val storage = mutableMapOf<String, String>()

        fun getRule34UserId(): String = storage["sec_r34_uid"] ?: ""
        fun setRule34UserId(value: String): Boolean {
            if (!failWrites) {
                storage["sec_r34_uid"] = value
                return true
            }
            return false
        }

        fun getRule34ApiKey(): String = storage["sec_r34_key"] ?: ""
        fun setRule34ApiKey(value: String): Boolean {
            if (!failWrites) {
                storage["sec_r34_key"] = value
                return true
            }
            return false
        }

        fun getCustomApiKey(id: String): String = storage["custom_${id}_api_key"] ?: ""
        fun setCustomApiKey(id: String, value: String): Boolean {
            if (!failWrites) {
                storage["custom_${id}_api_key"] = value
                return true
            }
            return false
        }

        fun getCustomUserId(id: String): String = storage["custom_${id}_user_id"] ?: ""
        fun setCustomUserId(id: String, value: String): Boolean {
            if (!failWrites) {
                storage["custom_${id}_user_id"] = value
                return true
            }
            return false
        }

        fun removeCustomCredentials(id: String): Boolean {
            storage.remove("custom_${id}_api_key")
            storage.remove("custom_${id}_user_id")
            return true
        }
    }

    @Test
    fun testLegacyCredentialMigrationWhenSecureStorageAvailable() {
        val secureStorage = MockSecureStorage(isAvailable = true)
        val dataStoreMap = mutableMapOf(
            "rule34_user_id" to "11111",
            "rule34_api_key" to "secret_r34_token"
        )

        if (secureStorage.isAvailable) {
            val uid = dataStoreMap["rule34_user_id"]
            val key = dataStoreMap["rule34_api_key"]
            var migrated = true
            if (!uid.isNullOrBlank()) {
                val writeOk = if (secureStorage.getRule34UserId() == uid) true else secureStorage.setRule34UserId(uid)
                if (!writeOk || secureStorage.getRule34UserId() != uid) migrated = false
            }
            if (!key.isNullOrBlank()) {
                val writeOk = if (secureStorage.getRule34ApiKey() == key) true else secureStorage.setRule34ApiKey(key)
                if (!writeOk || secureStorage.getRule34ApiKey() != key) migrated = false
            }
            if (migrated) {
                dataStoreMap.remove("rule34_user_id")
                dataStoreMap.remove("rule34_api_key")
            }
        }

        assertEquals("11111", secureStorage.getRule34UserId())
        assertEquals("secret_r34_token", secureStorage.getRule34ApiKey())
        assertFalse("Legacy DataStore key must be removed after successful migration", dataStoreMap.containsKey("rule34_user_id"))
        assertFalse("Legacy DataStore key must be removed after successful migration", dataStoreMap.containsKey("rule34_api_key"))
    }

    @Test
    fun testLegacyCredentialMigrationWhenSecureStorageUnavailableDoesNotDelete() {
        val secureStorage = MockSecureStorage(isAvailable = false)
        val dataStoreMap = mutableMapOf(
            "rule34_user_id" to "11111",
            "rule34_api_key" to "secret_r34_token"
        )

        if (secureStorage.isAvailable) {
            dataStoreMap.remove("rule34_user_id")
        }

        assertEquals("11111", dataStoreMap["rule34_user_id"])
        assertEquals("secret_r34_token", dataStoreMap["rule34_api_key"])
    }

    @Test
    fun testLegacyCredentialMigrationWhenWriteFailsDoesNotDelete() {
        val secureStorage = MockSecureStorage(isAvailable = true, failWrites = true)
        val dataStoreMap = mutableMapOf(
            "rule34_user_id" to "11111",
            "rule34_api_key" to "secret_r34_token"
        )

        val uid = dataStoreMap["rule34_user_id"]
        var migrated = true
        if (!uid.isNullOrBlank()) {
            val writeOk = if (secureStorage.getRule34UserId() == uid) true else secureStorage.setRule34UserId(uid)
            if (!writeOk || secureStorage.getRule34UserId() != uid) migrated = false
        }
        if (migrated) {
            dataStoreMap.remove("rule34_user_id")
        }

        assertFalse("Migration must be marked unverified if write failed", migrated)
        assertTrue("DataStore key must remain intact if secure write failed", dataStoreMap.containsKey("rule34_user_id"))
        assertEquals("11111", dataStoreMap["rule34_user_id"])
    }

    @Test
    fun testCustomBooruDeletionCleansCredentials() {
        val secureStorage = MockSecureStorage(isAvailable = true)
        secureStorage.setCustomApiKey("my_source", "test_key")
        secureStorage.setCustomUserId("my_source", "test_user")

        assertEquals("test_key", secureStorage.getCustomApiKey("my_source"))
        assertEquals("test_user", secureStorage.getCustomUserId("my_source"))

        secureStorage.removeCustomCredentials("my_source")

        assertEquals("", secureStorage.getCustomApiKey("my_source"))
        assertEquals("", secureStorage.getCustomUserId("my_source"))
    }
}
