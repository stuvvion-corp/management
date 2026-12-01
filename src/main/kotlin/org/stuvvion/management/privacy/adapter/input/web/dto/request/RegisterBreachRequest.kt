package org.stuvvion.management.privacy.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.PositiveOrZero
import jakarta.validation.constraints.Size
import java.time.Instant
import org.stuvvion.management.privacy.domain.model.BreachSeverity

data class RegisterBreachRequest(
    @field:NotBlank @field:Size(max = 200) val title: String,
    @field:NotBlank @field:Size(max = 4000) val description: String,
    val severity: BreachSeverity,
    val detectedAt: Instant? = null,
    val dataCategories: List<@Size(max = 100) String> = emptyList(),
    @field:PositiveOrZero val affectedSubjectsEstimate: Int? = null,
)
