package org.stuvvion.management.entitlements.adapter.input.web.dto.request

import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotNull
import java.util.UUID

data class AssignSubscriptionRequest(
    @field:NotNull val planVersionId: UUID?,
    @field:NotNull @field:Min(0) @field:Max(90) val trialDays: Int?,
)