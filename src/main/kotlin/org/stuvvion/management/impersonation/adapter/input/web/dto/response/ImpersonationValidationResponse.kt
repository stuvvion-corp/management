package org.stuvvion.management.impersonation.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID

/** `platformOperationsAllowed` es SIEMPRE false: una sesión suplantada jamás ejecuta operaciones de plataforma. */
data class ImpersonationValidationResponse(
    val sessionId: UUID,
    val realActorId: String,
    val effectiveUserId: String,
    val organizationId: UUID,
    val appKey: String,
    val expiresAt: Instant,
    val impersonated: Boolean = true,
    val platformOperationsAllowed: Boolean = false,
)
