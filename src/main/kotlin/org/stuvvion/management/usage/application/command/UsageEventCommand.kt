package org.stuvvion.management.usage.application.command

import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import org.stuvvion.management.usage.domain.model.UsageKind

data class UsageEventCommand(
    val eventId: String,
    val organizationId: UUID,
    val appKey: String,
    val metric: String,
    val kind: UsageKind,
    val quantity: BigDecimal,
    val unit: String,
    val occurredAt: Instant,
    val correctsEventId: String?,
    val correlationId: String?,
    val schemaVersion: Int,
)