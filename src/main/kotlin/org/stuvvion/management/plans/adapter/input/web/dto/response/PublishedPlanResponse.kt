package org.stuvvion.management.plans.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.plans.domain.model.PlanVisibility

data class PublishedPlanResponse(
    val planId: UUID,
    val appKey: String,
    val planKey: String,
    val name: String,
    val visibility: PlanVisibility,
    val versionId: UUID,
    val versionNumber: Int,
    val price: PriceResponse,
    val publishedAt: Instant,
    val grants: List<GrantResponse>? = null,
)