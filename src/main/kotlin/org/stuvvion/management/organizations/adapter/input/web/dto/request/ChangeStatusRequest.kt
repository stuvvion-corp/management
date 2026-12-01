package org.stuvvion.management.organizations.adapter.input.web.dto.request

import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.PositiveOrZero
import org.stuvvion.management.organizations.domain.model.OrganizationStatus

data class ChangeStatusRequest(
    @field:NotNull val status: OrganizationStatus?,
    @field:NotNull @field:PositiveOrZero val expectedVersion: Long?,
)