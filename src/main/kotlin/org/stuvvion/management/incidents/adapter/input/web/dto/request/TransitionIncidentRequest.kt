package org.stuvvion.management.incidents.adapter.input.web.dto.request

import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size
import org.stuvvion.management.incidents.domain.model.IncidentStatus

data class TransitionIncidentRequest(
    @field:NotNull val status: IncidentStatus?,
    @field:Size(max = 2000) val note: String?,
    @field:NotNull val expectedVersion: Long?,
)
