package org.stuvvion.management.credentials.adapter.output.security

import java.nio.charset.StandardCharsets.UTF_8
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.slf4j.LoggerFactory
import org.stuvvion.management.credentials.application.port.output.CredentialCipher

/**
 * AES-256-GCM, random 96-bit IV per value, credential key as associated data. Format: base64(iv || ciphertext+tag).
 * The data key is derived (HMAC-SHA256) from a master key that lives in the environment, never in the database, so a database
 * dump alone does not reveal any secret. [previousKeys] lets values written with an older master key be read during a rotation.
 * A KMS-backed implementation of [CredentialCipher] can replace this class without touching anything else.
 */
class AesGcmCredentialCipher(
    override val keyId: String,
    masterKeyBase64: String,
    previousKeys: Map<String, String> = emptyMap(),
) : CredentialCipher {
    private val log = LoggerFactory.getLogger(AesGcmCredentialCipher::class.java)
    private val random = SecureRandom()
    private val keys: Map<String, SecretKeySpec> = (previousKeys + (keyId to masterKeyBase64)).mapValues { (_, b64) -> derive(b64) }

    override fun encrypt(plain: String, associatedData: String): String {
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val c = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, keys.getValue(keyId), GCMParameterSpec(TAG_BITS, iv))
            updateAAD(associatedData.toByteArray(UTF_8))
        }
        return Base64.getEncoder().encodeToString(iv + c.doFinal(plain.toByteArray(UTF_8)))
    }

    override fun decrypt(cipher: String, keyId: String, associatedData: String): String {
        val key = keys[keyId] ?: run {
            log.error("Credential {} was encrypted with key '{}', which is not configured (CREDENTIALS_ENCRYPTION_KEY*)", associatedData, keyId)
            throw IllegalStateException("unknown credential key id")
        }
        return try {
            val all = Base64.getDecoder().decode(cipher)
            val c = Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, all, 0, IV_BYTES))
                updateAAD(associatedData.toByteArray(UTF_8))
            }
            String(c.doFinal(all, IV_BYTES, all.size - IV_BYTES), UTF_8)
        } catch (e: Exception) {
            log.error("Credential {} could not be decrypted with key '{}': {}", associatedData, keyId, e.javaClass.simpleName)
            throw IllegalStateException("credential could not be decrypted")
        }
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        val CONTEXT = "stuvvion/management/credentials/v1".toByteArray(UTF_8)

        fun derive(masterKeyBase64: String): SecretKeySpec {
            val master = Base64.getDecoder().decode(masterKeyBase64.trim())
            require(master.size == 32) { "credentials master key must be 32 bytes in base64" }
            val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(master, "HmacSHA256")) }
            return SecretKeySpec(mac.doFinal(CONTEXT), "AES")
        }
    }
}
