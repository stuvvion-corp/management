package org.stuvvion.management.plans.adapter.input.web.dto.response

data class PlanDetailResponse(
    val plan: PlanResponse,
    val versions: List<PlanVersionSummaryResponse>
)