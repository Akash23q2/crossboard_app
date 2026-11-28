package com.example.data

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class JwtDisplayClaims(
    val version: Int? = null,
    val pairId: String? = null
)

object JwtUtils {
    /**
     * Validates structural JWT format (3 non-empty Base64URL segments).
     * Cryptographic signature and version verification happen exclusively on the server.
     */
    fun isValidJwtFormat(token: String): Boolean {
        val trimmed = token.trim()
        if (trimmed.isEmpty()) return false
        val parts = trimmed.split('.')
        if (parts.size != 3) return false
        val segmentRegex = Regex("^[A-Za-z0-9_-]+$")
        return parts.all { it.isNotEmpty() && segmentRegex.matches(it) }
    }

    /**
     * Reads non-authoritative display claims (ver, pair_id) from a JWT payload for UI display.
     */
    fun extractDisplayClaims(token: String): JwtDisplayClaims {
        if (!isValidJwtFormat(token)) return JwtDisplayClaims()
        return try {
            val payloadPart = token.trim().split('.')[1]
            val decodedBytes = decodeBase64Url(payloadPart)
            val json = JSONObject(String(decodedBytes, StandardCharsets.UTF_8))

            val ver = when {
                json.has("ver") && !json.isNull("ver") -> json.optInt("ver", -1).takeIf { it >= 0 }
                json.has("version") && !json.isNull("version") -> json.optInt("version", -1).takeIf { it >= 0 }
                json.has("current_version") && !json.isNull("current_version") -> json.optInt("current_version", -1).takeIf { it >= 0 }
                else -> null
            }

            val pairId = when {
                json.has("pair_id") && !json.isNull("pair_id") -> json.optString("pair_id").takeIf { it.isNotBlank() }
                json.has("pairId") && !json.isNull("pairId") -> json.optString("pairId").takeIf { it.isNotBlank() }
                json.has("sub") && !json.isNull("sub") -> json.optString("sub").takeIf { it.isNotBlank() }
                else -> null
            }

            JwtDisplayClaims(version = ver, pairId = pairId)
        } catch (_: Exception) {
            JwtDisplayClaims()
        }
    }

    private fun decodeBase64Url(input: String): ByteArray {
        val padded = when (input.length % 4) {
            2 -> "$input=="
            3 -> "$input="
            else -> input
        }
        return try {
            Base64.decode(padded, Base64.URL_SAFE or Base64.NO_WRAP)
        } catch (_: Throwable) {
            java.util.Base64.getUrlDecoder().decode(padded)
        }
    }
}

/**
 * Encrypts the stored pairing JWT at rest using Android Keystore (AES-256-GCM)
 * when available, falling back to app-private SharedPreferences in non-Keystore
 * environments (such as JVM unit tests).
 */
class SecureTokenStore(private val prefs: SharedPreferences) {

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "crossboard_jwt_aes_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val ENC_PREFIX = "enc:v1:"
        private const val PLAIN_PREFIX = "raw:v1:"
        private const val KEY_AUTH_JWT = "auth_jwt_secure"
    }

    fun saveToken(jwt: String) {
        val trimmed = jwt.trim()
        if (trimmed.isEmpty()) {
            clearToken()
            return
        }
        val encoded = encryptWithKeystore(trimmed) ?: (PLAIN_PREFIX + encodeBase64(trimmed.toByteArray(StandardCharsets.UTF_8)))
        prefs.edit().putString(KEY_AUTH_JWT, encoded).apply()
    }

    fun getToken(): String? {
        val stored = prefs.getString(KEY_AUTH_JWT, null)?.takeIf { it.isNotBlank() } ?: return null
        return when {
            stored.startsWith(ENC_PREFIX) -> decryptWithKeystore(stored)
            stored.startsWith(PLAIN_PREFIX) -> {
                try {
                    val raw = decodeBase64(stored.removePrefix(PLAIN_PREFIX))
                    String(raw, StandardCharsets.UTF_8).takeIf { it.isNotBlank() }
                } catch (_: Exception) {
                    null
                }
            }
            else -> null
        }
    }

    fun clearToken() {
        prefs.edit().remove(KEY_AUTH_JWT).apply()
    }

    private fun getOrCreateSecretKey(): SecretKey? {
        return try {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGen.init(spec)
            keyGen.generateKey()
        } catch (_: Throwable) {
            null
        }
    }

    private fun encryptWithKeystore(plainText: String): String? {
        return try {
            val key = getOrCreateSecretKey() ?: return null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
            "$ENC_PREFIX${encodeBase64(iv)}:${encodeBase64(cipherBytes)}"
        } catch (_: Throwable) {
            null
        }
    }

    private fun decryptWithKeystore(stored: String): String? {
        return try {
            val payload = stored.removePrefix(ENC_PREFIX)
            val parts = payload.split(':')
            if (parts.size != 2) return null
            val iv = decodeBase64(parts[0])
            val cipherBytes = decodeBase64(parts[1])
            val key = getOrCreateSecretKey() ?: return null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            val plainBytes = cipher.doFinal(cipherBytes)
            String(plainBytes, StandardCharsets.UTF_8).takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
    }

    private fun encodeBase64(bytes: ByteArray): String {
        return try {
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (_: Throwable) {
            java.util.Base64.getEncoder().encodeToString(bytes)
        }
    }

    private fun decodeBase64(text: String): ByteArray {
        return try {
            Base64.decode(text, Base64.NO_WRAP)
        } catch (_: Throwable) {
            java.util.Base64.getDecoder().decode(text)
        }
    }
}
