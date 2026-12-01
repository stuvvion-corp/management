package org.stuvvion.management.plans.adapter.input.web.dto.request

import jakarta.validation.Valid
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.PositiveOrZero

data class UpdateVersionRequest(
    @field:NotNull @field:Valid val content: VersionContentRequest?,
    @field:NotNull @field:PositiveOrZero val expectedVersion: Long?,
)