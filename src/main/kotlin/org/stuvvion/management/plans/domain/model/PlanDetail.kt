package org.stuvvion.management.plans.domain.model

data class PlanDetail(
    val plan: Plan,
    val versions: List<PlanVersionSummary>
)