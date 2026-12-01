package org.stuvvion.management.plans.adapter.input.web.dto.response

data class PlanPageResponse(
    val items: List<PlanResponse>,
    val nextCursor: String?
)