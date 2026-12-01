package org.stuvvion.management.audit.domain.model

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.shared.domain.model.ActorType

data class AuditEvent(
    val id: UUID,
    val occurredAt: Instant,
    val actorId: String,
    val actorType: ActorType,
    val action: String,
    val targetType: String,
    val targetId: String?,
    val organizationId: UUID?,
    val outcome: AuditOutcome,
    val correlationId: String?,
    val metadataJson: String,
)
