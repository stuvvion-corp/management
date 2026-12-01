package org.stuvvion.management.incidents.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import java.util.UUID
import org.stuvvion.management.incidents.domain.model.Severity

data class CreateIncidentRequest(
    @field:NotBlank @field:Size(min = 3, max = 200) val title: String?,
    @field:Size(max = 4000) val description: String?,
    @field:NotNull val severity: Severity?,
    @field:Pattern(regexp = "^[a-z][a-z0-9-]{1,39}$") val appKey: String?,
    val organizationId: UUID?,
)
