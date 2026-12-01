package org.stuvvion.management.plans.application.command

import java.util.UUID
import org.stuvvion.management.plans.domain.model.PlanVisibility

data class CreatePlanCommand(
    val appKey: String,
    val planKey: String,
    val name: String,
    val visibility: PlanVisibility,
    val organizationId: UUID?,
)