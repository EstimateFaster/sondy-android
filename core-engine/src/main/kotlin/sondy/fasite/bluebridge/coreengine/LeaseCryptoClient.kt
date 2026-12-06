package sondy.fasite.bluebridge.coreengine

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.spec.MGF1ParameterSpec
import java.util.Arrays
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

/**
 * Ephemeral RSA-OAEP-SHA256 + AES-256-GCM lease decryption matching
 * Sondy Cloud `worker/src/lib/lease-crypto.ts` byte-for-byte.
 *
 * Security invariants:
 * - Ephemeral 2048-bit RSA keypair generated in RAM per lease; private key never leaves memory.
 * - Decrypted built-in API key lives exclusively inside [EphemeralSecret] in RAM and is
 *   explicitly zeroed when [EphemeralSecret.close] is called (completion, cancel, logout, expiry).
 * - Never written to Room, DataStore, files, logs, or Android Backup.
 */
class EphemeralSecret(initialValue: CharArray) : AutoCloseable {
    private val chars: CharArray = initialValue.copyOf()
    @Volatile
    private var cleared: Boolean = false

    fun asStringOrThrow(): String {
        check(!cleared) { "EphemeralSecret has been cleared" }
        return String(chars)
    }

    val isCleared: Boolean get() = cleared

    override fun close() {
        if (!cleared) {
            cleared = true
            Arrays.fill(chars, '\u0000')
        }
    }
}

data class EphemeralLeaseKeyPair(
    val keyPair: KeyPair,
    val spkiBase64Url: String,
)

object LeaseCryptoClient {

    private val json = Json { ignoreUnknownKeys = true }

    fun generateEphemeralRsaKeyPair(): EphemeralLeaseKeyPair {
        val gen = KeyPairGenerator.getInstance("RSA")
        gen.initialize(2048)
        val pair = gen.generateKeyPair()
        val spki = Base64.getUrlEncoder().withoutPadding().encodeToString(pair.public.encoded)
        return EphemeralLeaseKeyPair(pair, spki)
    }

    /**
     * Decrypts a Cloud lease envelope using the ephemeral RSA-OAEP-SHA256 private key and
     * verifies the AES-256-GCM authentication tag over [aad].
     */
    fun decryptLeaseEnvelope(
        privateKeyPair: EphemeralLeaseKeyPair,
        wrappedKeyBase64Url: String,
        ivBase64Url: String,
        ciphertextBase64Url: String,
        aad: String,
    ): EphemeralSecret {
        val wrappedBytes = decodeBase64Url(wrappedKeyBase64Url)
        val ivBytes = decodeBase64Url(ivBase64Url)
        val cipherBytes = decodeBase64Url(ciphertextBase64Url)

        val rsaCipher = Cipher.getInstance("RSA/ECB/OAEPPadding")
        val oaepSpec = OAEPParameterSpec(
            "SHA-256",
            "MGF1",
            MGF1ParameterSpec.SHA256,
            PSource.PSpecified.DEFAULT,
        )
        rsaCipher.init(Cipher.DECRYPT_MODE, privateKeyPair.keyPair.private, oaepSpec)
        val cekBytes = rsaCipher.doFinal(wrappedBytes)
        var plainBytes: ByteArray? = null
        try {
            val aesCipher = Cipher.getInstance("AES/GCM/NoPadding")
            val gcmSpec = GCMParameterSpec(128, ivBytes)
            aesCipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(cekBytes, "AES"), gcmSpec)
            aesCipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
            plainBytes = aesCipher.doFinal(cipherBytes)
            val root = json.parseToJsonElement(String(plainBytes, Charsets.UTF_8)).jsonObject
            val apiKey = root["apiKey"]?.jsonPrimitive?.content
                ?: throw IllegalStateException("Decrypted lease envelope missing apiKey")
            return EphemeralSecret(apiKey.toCharArray())
        } finally {
            Arrays.fill(cekBytes, 0.toByte())
            plainBytes?.let { Arrays.fill(it, 0.toByte()) }
        }
    }

    private fun decodeBase64Url(input: String): ByteArray {
        val normalized = input.trim().replace('-', '+').replace('_', '/')
        val pad = (4 - normalized.length % 4) % 4
        return Base64.getDecoder().decode(normalized + "=".repeat(pad))
    }
}
