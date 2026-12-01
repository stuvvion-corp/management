package org.stuvvion.management.plans.domain.model

import java.time.Instant
import java.util.UUID

data class PublishedPlanSummary(
    val plan: Plan,
    val versionId: UUID,
    val versionNumber: Int,
    val price: Price,
    val publishedAt: Instant,
)