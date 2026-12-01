package org.stuvvion.management.incidents.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size

data class AssignIncidentRequest(
    @field:NotBlank @field:Size(max = 200) val assignee: String?,
    @field:NotNull val expectedVersion: Long?,
)
