package org.stuvvion.management.adminauth.domain.service

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** Tokens opacos de alta entropía (refresh, reset, desafío MFA, códigos de recuperación). Solo se persiste el SHA-256. */
object OpaqueTokens {
    private val random = SecureRandom()
    private val RECOVERY_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    fun newToken(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))

    fun hash(value: String): String = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    /** Formato xxxxx-xxxxx (50 bits). */
    fun newRecoveryCode(): String = (1..10).map { RECOVERY_ALPHABET[random.nextInt(RECOVERY_ALPHABET.length)] }.joinToString("").let { it.take(5) + "-" + it.drop(5) }

    fun normalizeRecovery(code: String): String = code.trim().uppercase()
}
