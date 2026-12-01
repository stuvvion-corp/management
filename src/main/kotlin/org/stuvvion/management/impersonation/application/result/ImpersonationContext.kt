package org.stuvvion.management.impersonation.application.result

import java.time.Instant
import java.util.UUID

/** Lo que una aplicación necesita para operar como el usuario efectivo, dejando constancia del actor real. */
data class ImpersonationContext(
    val sessionId: UUID,
    val actorId: String,
    val effectiveUserId: String,
    val organizationId: UUID,
    val appKey: String,
    val expiresAt: Instant,
)
