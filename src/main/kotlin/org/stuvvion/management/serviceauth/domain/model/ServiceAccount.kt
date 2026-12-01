package org.stuvvion.management.serviceauth.domain.model

import java.time.Instant
import java.util.UUID

/** First-party application identity that calls Management with OAuth2 client_credentials. */
data class ServiceAccount(
    val id: UUID,
    val clientId: String,
    val description: String,
    val secretHash: String,
    val previousSecretHash: String?,
    val previousValidUntil: Instant?,
    val scopes: Set<String>,
    val appKey: String?,
    val enabled: Boolean,
    val failedAttempts: Int,
    val lockedUntil: Instant?,
    val lastUsedAt: Instant?,
    val rotatedAt: Instant?,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    fun isLocked(now: Instant): Boolean = lockedUntil?.isAfter(now) == true

    /** Accepts the current secret, or the previous one while its grace period is open. */
    fun matches(hash: String, now: Instant): Boolean {
        if (constantTimeEquals(secretHash, hash)) return true
        val prev = previousSecretHash ?: return false
        return previousValidUntil?.isAfter(now) == true && constantTimeEquals(prev, hash)
    }

    private fun constantTimeEquals(a: String, b: String): Boolean =
        java.security.MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
}
