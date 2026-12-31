package com.booru.app.data.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class KeystoreCipher(private val alias: String) {

    @Volatile
    private var cachedKey: SecretKey? = null
    private val keyLock = Any()

    private fun getKey(): SecretKey = cachedKey ?: synchronized(keyLock) {
        cachedKey ?: loadOrCreateKey().also { cachedKey = it }
    }

    fun resetKey() {
        synchronized(keyLock) {
            cachedKey = null
            deleteKey(alias)
        }
    }

    fun ensureKey() {
        getKey()
    }

    fun encrypt(plain: String, associatedData: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        try {
            cipher.init(Cipher.ENCRYPT_MODE, getKey())
        } catch (e: KeyPermanentlyInvalidatedException) {
            resetKey()
            cipher.init(Cipher.ENCRYPT_MODE, getKey())
        } catch (e: InvalidKeyException) {
            resetKey()
            cipher.init(Cipher.ENCRYPT_MODE, getKey())
        }
        cipher.updateAAD(associatedData.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        val sealed = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val out = ByteArray(1 + iv.size + sealed.size)
        out[0] = iv.size.toByte()
        System.arraycopy(iv, 0, out, 1, iv.size)
        System.arraycopy(sealed, 0, out, 1 + iv.size, sealed.size)
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    fun decrypt(encoded: String, associatedData: String): String {
        val data = Base64.decode(encoded, Base64.NO_WRAP)
        require(data.isNotEmpty()) { "Empty payload" }
        val ivSize = data[0].toInt()
        require(ivSize in 12..16 && data.size > 1 + ivSize) { "Malformed payload" }
        val iv = data.copyOfRange(1, 1 + ivSize)
        val sealed = data.copyOfRange(1 + ivSize, data.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getKey(), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(associatedData.toByteArray(Charsets.UTF_8))
        return String(cipher.doFinal(sealed), Charsets.UTF_8)
    }

    private fun loadOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = try {
            keyStore.getKey(alias, null) as? SecretKey
        } catch (_: UnrecoverableKeyException) {
            try {
                keyStore.deleteEntry(alias)
            } catch (_: Exception) {
            }
            null
        }
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_BITS = 128

        fun deleteKey(alias: String) {
            try {
                KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }.deleteEntry(alias)
            } catch (_: Exception) {
            }
        }
    }
}
