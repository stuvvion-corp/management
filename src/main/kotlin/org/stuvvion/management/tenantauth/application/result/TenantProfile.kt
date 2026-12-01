package org.stuvvion.management.tenantauth.application.result

import java.time.Instant
import java.util.UUID

data class TenantProfile(
    val userId: UUID,
    val email: String,
    val displayName: String,
    val role: String,
    val emailVerified: Boolean,
    val organizationId: UUID,
    val organizationSlug: String,
    val organizationName: String,
    val lastLoginAt: Instant?,
)
