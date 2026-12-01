package org.stuvvion.management.usage.domain.model

import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

data class UsageEvent(
    val eventId: String,
    val organizationId: UUID,
    val appKey: String,
    val metric: String,
    val kind: UsageKind,
    val quantity: BigDecimal,
    val unit: String,
    val occurredAt: Instant,
    val period: String,
    val correctsEventId: String?,
    val correlationId: String?,
    val schemaVersion: Int,
)