package org.stuvvion.management.plans.domain.model

data class PublishedPlanDetail(
    val summary: PublishedPlanSummary,
    val grants: List<EntitlementGrant>
)