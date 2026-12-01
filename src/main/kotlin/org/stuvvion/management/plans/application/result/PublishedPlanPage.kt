package org.stuvvion.management.plans.application.result

import org.stuvvion.management.plans.application.query.PlanCursor
import org.stuvvion.management.plans.domain.model.PublishedPlanSummary

data class PublishedPlanPage(
    val items: List<PublishedPlanSummary>,
    val next: PlanCursor?
)