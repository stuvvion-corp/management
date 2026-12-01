package org.stuvvion.management.plans.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size
import java.util.UUID
import org.stuvvion.management.plans.domain.model.PlanVisibility

data class CreatePlanRequest(
    @field:NotBlank @field:Size(max = 40) val appKey: String,
    @field:NotBlank @field:Size(max = 40) val planKey: String,
    @field:NotBlank @field:Size(max = 200) val name: String,
    @field:NotNull val visibility: PlanVisibility?,
    val organizationId: UUID? = null,
)