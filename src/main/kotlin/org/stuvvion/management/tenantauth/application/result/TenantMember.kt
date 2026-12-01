package org.stuvvion.management.tenantauth.application.result

import java.time.Instant
import java.util.UUID

data class TenantMember(
    val userId: UUID,
    val email: String,
    val displayName: String,
    val role: String,
    val enabled: Boolean,
    val emailVerified: Boolean,
    val invitationPending: Boolean,
    val createdAt: Instant,
)
