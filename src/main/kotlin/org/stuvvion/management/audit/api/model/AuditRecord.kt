package org.stuvvion.management.audit.api.model

import java.util.UUID
import org.stuvvion.management.shared.domain.model.Actor

data class AuditRecord(
    val actor: Actor,
    val action: String,
    val targetType: String,
    val targetId: String?,
    val organizationId: UUID?,
    val outcome: AuditOutcome,
    val correlationId: String?,
    val metadata: Map<String, String> = emptyMap(),
)