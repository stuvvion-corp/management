package org.stuvvion.management.tenantauth.domain.model

import java.time.Instant
import java.util.UUID

data class TenantSession(
    val id: UUID,
    val userId: UUID,
    val refreshHash: String,
    val previousRefreshHash: String?,
    val ip: String?,
    val userAgent: String?,
    val createdAt: Instant,
    val lastUsedAt: Instant,
    val expiresAt: Instant,
    val revokedAt: Instant?,
)
