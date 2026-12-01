package org.stuvvion.management.plans.adapter.input.web.dto.response

data class PublishedPlanPageResponse(
    val items: List<PublishedPlanResponse>,
    val nextCursor: String?
)