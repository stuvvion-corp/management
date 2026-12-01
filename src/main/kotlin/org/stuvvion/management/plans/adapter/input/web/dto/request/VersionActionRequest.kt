package org.stuvvion.management.plans.adapter.input.web.dto.request

import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.PositiveOrZero

data class VersionActionRequest(
    @field:NotNull @field:PositiveOrZero val expectedVersion: Long?
)