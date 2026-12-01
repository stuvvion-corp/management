package org.stuvvion.management.impersonation.domain.service

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import org.stuvvion.management.impersonation.domain.model.GeneratedGrant

/** Token opaco de 256 bits; en BD solo se guarda su hash SHA-256 (hex). */
object ImpersonationTokens {
    private val random = SecureRandom()

    fun generate(): GeneratedGrant {
        val bytes = ByteArray(32).also(random::nextBytes)
        val token = "imp_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        return GeneratedGrant(token, hash(token))
    }

    fun hash(token: String): String =
        MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}
