package org.stuvvion.management.adminauth.adapter.output.security

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.stuvvion.management.adminauth.application.port.output.SecretCipher

/** AES-256-GCM con IV aleatorio por mensaje. Formato: base64(iv || ciphertext+tag). La clave viene del entorno, nunca de la BD. */
class AesGcmSecretCipher(base64Key: String) : SecretCipher {
    private val key = SecretKeySpec(Base64.getDecoder().decode(base64Key).also { require(it.size == 32) { "ADMIN_MFA_ENCRYPTION_KEY must be 32 bytes in base64" } }, "AES")
    private val random = SecureRandom()

    override fun encrypt(plain: String): String {
        val iv = ByteArray(12).also(random::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv)) }
        return Base64.getEncoder().encodeToString(iv + c.doFinal(plain.toByteArray()))
    }

    override fun decrypt(cipher: String): String {
        val all = Base64.getDecoder().decode(cipher)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, all.copyOfRange(0, 12))) }
        return String(c.doFinal(all, 12, all.size - 12))
    }
}
