package org.stuvvion.management.adminauth.domain.model

import java.time.Instant
import java.util.UUID

data class AdminUser(
    val id: UUID,
    val email: String,
    val displayName: String,
    val passwordHash: String?,
    val enabled: Boolean,
    val roles: Set<String>,
    val mfaSecretEnc: String?,
    val mfaConfirmedAt: Instant?,
    val mfaLastStep: Long?,
    val failedAttempts: Int,
    val lockedUntil: Instant?,
    val passwordChangedAt: Instant?,
    val lastLoginAt: Instant?,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    val mfaEnabled: Boolean get() = mfaConfirmedAt != null && mfaSecretEnc != null
    fun isLocked(now: Instant): Boolean = lockedUntil?.isAfter(now) == true
}
