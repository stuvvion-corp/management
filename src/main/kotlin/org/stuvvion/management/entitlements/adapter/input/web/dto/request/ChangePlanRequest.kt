package org.stuvvion.management.entitlements.adapter.input.web.dto.request

import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.PositiveOrZero
import java.util.UUID
import org.stuvvion.management.entitlements.application.command.ChangeTiming

data class ChangePlanRequest(
    @field:NotNull val planVersionId: UUID?,
    @field:NotNull val timing: ChangeTiming?,
    @field:NotNull @field:PositiveOrZero val expectedVersion: Long?,
)
