package org.stuvvion.management.tenantauth.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID

data class TenantMemberResponse(
    val id: UUID, val email: String, val displayName: String, val role: String, val enabled: Boolean, val emailVerified: Boolean,
    val invitationPending: Boolean, val createdAt: Instant,
)
