package org.stuvvion.management.tenantauth.domain.model

import java.time.Instant
import java.util.UUID

data class TenantUser(
    val id: UUID,
    val organizationId: UUID,
    val email: String,
    val displayName: String,
    val passwordHash: String?,
    val role: TenantRole,
    val enabled: Boolean,
    val emailVerifiedAt: Instant?,
    val termsAcceptedAt: Instant?,
    val failedAttempts: Int,
    val lockedUntil: Instant?,
    val passwordChangedAt: Instant?,
    val lastLoginAt: Instant?,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    val emailVerified: Boolean get() = emailVerifiedAt != null
    fun isLocked(now: Instant): Boolean = lockedUntil?.isAfter(now) == true
}
