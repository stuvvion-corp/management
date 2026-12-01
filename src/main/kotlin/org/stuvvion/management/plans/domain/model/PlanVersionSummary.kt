package org.stuvvion.management.plans.domain.model

import java.time.Instant
import java.util.UUID

data class PlanVersionSummary(
    val id: UUID,
    val number: Int,
    val status: PlanVersionStatus,
    val price: Price,
    val publishedAt: Instant?,
    val retiredAt: Instant?,
    val version: Long,
)