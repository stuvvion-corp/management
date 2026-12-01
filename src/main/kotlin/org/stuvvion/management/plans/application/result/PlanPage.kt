package org.stuvvion.management.plans.application.result

import org.stuvvion.management.plans.application.query.PlanCursor
import org.stuvvion.management.plans.domain.model.Plan

data class PlanPage(
    val items: List<Plan>,
    val next: PlanCursor?
)