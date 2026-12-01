package org.stuvvion.management.tenantauth.domain.service

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** Tokens opacos de alta entropía (refresh, verificación, reset, invitación, código SSO). Solo se persiste el SHA-256. */
object TenantOpaqueTokens {
    private val random = SecureRandom()

    fun newToken(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))

    fun hash(value: String): String = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
}
