package org.stuvvion.management.plans.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID

data class PlanVersionSummaryResponse(
    val id: UUID,
    val number: Int,
    val status: String,
    val price: PriceResponse,
    val publishedAt: Instant?,
    val retiredAt: Instant?,
    val version: Long,
)