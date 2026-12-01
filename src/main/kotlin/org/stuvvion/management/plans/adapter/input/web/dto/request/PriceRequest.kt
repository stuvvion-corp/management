package org.stuvvion.management.plans.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.PositiveOrZero
import jakarta.validation.constraints.Size

data class PriceRequest(
    @field:NotBlank @field:Size(max = 3) val currency: String,
    @field:NotNull @field:PositiveOrZero val amountMinor: Long?,
    @field:NotBlank @field:Size(max = 20) val chargeType: String,
    @field:Size(max = 20) val period: String? = null,
)