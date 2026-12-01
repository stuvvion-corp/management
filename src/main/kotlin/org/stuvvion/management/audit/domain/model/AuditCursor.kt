package org.stuvvion.management.audit.domain.model

import java.time.Instant
import java.util.UUID

data class AuditCursor(
    val occurredAt: Instant,
    val id: UUID
)