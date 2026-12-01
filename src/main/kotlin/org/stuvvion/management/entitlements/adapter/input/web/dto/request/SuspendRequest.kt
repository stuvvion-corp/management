package org.stuvvion.management.entitlements.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.PositiveOrZero
import jakarta.validation.constraints.Size

data class SuspendRequest(
    @field:NotBlank @field:Size(max = 500) val reason: String,
    @field:NotNull @field:PositiveOrZero val expectedVersion: Long?,
)
