package org.stuvvion.management.plans.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.plans.domain.model.PlanVisibility

data class PlanResponse(
    val id: UUID,
    val appKey: String,
    val planKey: String,
    val name: String,
    val visibility: PlanVisibility,
    val organizationId: UUID?,
    val createdBy: String,
    val createdAt: Instant,
    val updatedAt: Instant,
)