package org.stuvvion.management.billing.domain.model

import java.time.Instant
import java.util.UUID

data class Rate(
    val id: UUID,
    val planVersionId: UUID,
    val metric: String,
    val currency: String,
    val priceMinor: Long,
    val perUnits: Long,
    val createdBy: String,
    val createdAt: Instant,
    val updatedAt: Instant,
)