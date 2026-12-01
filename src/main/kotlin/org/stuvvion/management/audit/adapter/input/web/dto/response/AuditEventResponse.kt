package org.stuvvion.management.audit.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID

data class AuditEventResponse(
    val id: UUID,
    val occurredAt: Instant,
    val actorId: String,
    val actorType: String,
    val action: String,
    val targetType: String,
    val targetId: String?,
    val organizationId: UUID?,
    val outcome: String,
    val correlationId: String?,
)