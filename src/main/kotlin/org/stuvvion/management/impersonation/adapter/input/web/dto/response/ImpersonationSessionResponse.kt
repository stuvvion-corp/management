package org.stuvvion.management.impersonation.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID

data class ImpersonationSessionResponse(
    val id: UUID,
    val actorId: String,
    val targetUserId: String,
    val organizationId: UUID,
    val appKey: String,
    val reason: String,
    val status: String,
    val startedAt: Instant,
    val expiresAt: Instant,
    val endedAt: Instant?,
    val endedBy: String?,
)
