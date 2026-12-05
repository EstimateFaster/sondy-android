package sondy.fasite.bluebridge.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import sondy.fasite.bluebridge.network.StoredTokens
import sondy.fasite.bluebridge.network.TokenStore
import sondy.fasite.bluebridge.network.dto.QuotaDto
import sondy.fasite.bluebridge.network.dto.SubscriptionDto
import sondy.fasite.bluebridge.network.dto.UserDto
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed Android Keystore AES-256-GCM encryption helper.
 * Used exclusively for OAuth session tokens, PKCE pending verifier, and user custom model API keys.
 */
class KeystoreCrypto(private val keyAlias: String = DEFAULT_ALIAS) {

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + ciphertext.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    fun decrypt(encoded: String): String? = runCatching {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        val ivLen = combined[0].toInt() and 0xFF
        if (ivLen <= 0 || combined.size <= 1 + ivLen) return null
        val iv = combined.copyOfRange(1, 1 + ivLen)
        val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }.getOrNull()

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val DEFAULT_ALIAS = "sondy_master_aes_gcm_v1"
    }
}

@Serializable
data class PendingOAuthState(
    val loginId: String,
    val codeVerifier: String,
    val expiresAt: String,
    val createdAtMs: Long,
)

@Serializable
private data class EncryptedTokensPayload(
    val accessToken: String,
    val refreshToken: String,
    val accessExpiresAt: String,
    val refreshExpiresAt: String,
    val userId: String,
)

class SecureSessionStore(
    context: Context,
    private val crypto: KeystoreCrypto = KeystoreCrypto(),
) : TokenStore {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    override suspend fun readTokens(): StoredTokens? = withContext(Dispatchers.IO) {
        val raw = prefs.getString(KEY_TOKENS, null) ?: return@withContext null
        val plain = crypto.decrypt(raw) ?: return@withContext null
        runCatching {
            val payload = json.decodeFromString(EncryptedTokensPayload.serializer(), plain)
            StoredTokens(
                accessToken = payload.accessToken,
                refreshToken = payload.refreshToken,
                accessExpiresAt = payload.accessExpiresAt,
                refreshExpiresAt = payload.refreshExpiresAt,
                userId = payload.userId,
            )
        }.getOrNull()
    }

    override suspend fun writeTokens(tokens: StoredTokens) = withContext(Dispatchers.IO) {
        val payload = EncryptedTokensPayload(
            accessToken = tokens.accessToken,
            refreshToken = tokens.refreshToken,
            accessExpiresAt = tokens.accessExpiresAt,
            refreshExpiresAt = tokens.refreshExpiresAt,
            userId = tokens.userId,
        )
        val encrypted = crypto.encrypt(json.encodeToString(payload))
        prefs.edit().putString(KEY_TOKENS, encrypted).apply()
    }

    override suspend fun clearTokens() = withContext(Dispatchers.IO) {
        prefs.edit()
            .remove(KEY_TOKENS)
            .remove(KEY_USER)
            .remove(KEY_SUBSCRIPTION)
            .remove(KEY_QUOTA)
            .remove(KEY_PENDING_OAUTH)
            .apply()
    }

    suspend fun saveCachedUser(user: UserDto) = withContext(Dispatchers.IO) {
        val encrypted = crypto.encrypt(json.encodeToString(user))
        prefs.edit().putString(KEY_USER, encrypted).apply()
    }

    suspend fun readCachedUser(): UserDto? = withContext(Dispatchers.IO) {
        val raw = prefs.getString(KEY_USER, null) ?: return@withContext null
        val plain = crypto.decrypt(raw) ?: return@withContext null
        runCatching { json.decodeFromString(UserDto.serializer(), plain) }.getOrNull()
    }

    suspend fun saveCachedSubscription(subscription: SubscriptionDto) = withContext(Dispatchers.IO) {
        val encrypted = crypto.encrypt(json.encodeToString(subscription))
        prefs.edit().putString(KEY_SUBSCRIPTION, encrypted).apply()
    }

    suspend fun readCachedSubscription(): SubscriptionDto? = withContext(Dispatchers.IO) {
        val raw = prefs.getString(KEY_SUBSCRIPTION, null) ?: return@withContext null
        val plain = crypto.decrypt(raw) ?: return@withContext null
        runCatching { json.decodeFromString(SubscriptionDto.serializer(), plain) }.getOrNull()
    }

    suspend fun saveCachedQuota(quota: QuotaDto) = withContext(Dispatchers.IO) {
        val encrypted = crypto.encrypt(json.encodeToString(quota))
        prefs.edit().putString(KEY_QUOTA, encrypted).apply()
    }

    suspend fun readCachedQuota(): QuotaDto? = withContext(Dispatchers.IO) {
        val raw = prefs.getString(KEY_QUOTA, null) ?: return@withContext null
        val plain = crypto.decrypt(raw) ?: return@withContext null
        runCatching { json.decodeFromString(QuotaDto.serializer(), plain) }.getOrNull()
    }

    suspend fun savePendingOAuth(state: PendingOAuthState) = withContext(Dispatchers.IO) {
        val encrypted = crypto.encrypt(json.encodeToString(state))
        prefs.edit().putString(KEY_PENDING_OAUTH, encrypted).apply()
    }

    suspend fun readPendingOAuth(): PendingOAuthState? = withContext(Dispatchers.IO) {
        val raw = prefs.getString(KEY_PENDING_OAUTH, null) ?: return@withContext null
        val plain = crypto.decrypt(raw) ?: return@withContext null
        runCatching { json.decodeFromString(PendingOAuthState.serializer(), plain) }.getOrNull()
    }

    suspend fun clearPendingOAuth() = withContext(Dispatchers.IO) {
        prefs.edit().remove(KEY_PENDING_OAUTH).apply()
    }

    companion object {
        private const val PREFS_NAME = "sondy_secure_session_v1"
        private const val KEY_TOKENS = "enc_tokens"
        private const val KEY_USER = "enc_user"
        private const val KEY_SUBSCRIPTION = "enc_subscription"
        private const val KEY_QUOTA = "enc_quota"
        private const val KEY_PENDING_OAUTH = "enc_pending_oauth"
    }
}

class SecureModelKeyStore(
    context: Context,
    private val crypto: KeystoreCrypto = KeystoreCrypto(),
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    suspend fun saveApiKey(profileId: String, apiKey: String) = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            prefs.edit().remove(keyFor(profileId)).apply()
        } else {
            prefs.edit().putString(keyFor(profileId), crypto.encrypt(apiKey.trim())).apply()
        }
    }

    suspend fun readApiKey(profileId: String): String? = withContext(Dispatchers.IO) {
        val raw = prefs.getString(keyFor(profileId), null) ?: return@withContext null
        crypto.decrypt(raw)
    }

    suspend fun hasApiKey(profileId: String): Boolean = withContext(Dispatchers.IO) {
        prefs.contains(keyFor(profileId))
    }

    suspend fun deleteApiKey(profileId: String) = withContext(Dispatchers.IO) {
        prefs.edit().remove(keyFor(profileId)).apply()
    }

    private fun keyFor(profileId: String): String = "model_key_$profileId"

    companion object {
        private const val PREFS_NAME = "sondy_secure_model_keys_v1"
    }
}
