package org.stuvvion.management.billing.adapter.input.web.dto.request

import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size
import java.util.UUID

data class RateRequest(
    @field:NotNull val planVersionId: UUID,
    @field:NotBlank @field:Size(max = 100) val metric: String,
    @field:NotBlank @field:Size(min = 3, max = 3) val currency: String,
    @field:Min(0) val priceMinor: Long,
    @field:Min(1) val perUnits: Long = 1,
)