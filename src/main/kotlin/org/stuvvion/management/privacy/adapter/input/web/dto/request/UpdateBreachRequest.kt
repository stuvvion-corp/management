package org.stuvvion.management.privacy.adapter.input.web.dto.request

import jakarta.validation.constraints.Size
import org.stuvvion.management.privacy.domain.model.BreachStatus

data class UpdateBreachRequest(
    val status: BreachStatus? = null,
    @field:Size(max = 4000) val containment: String? = null,
    @field:Size(max = 4000) val rootCause: String? = null,
    val authorityNotified: Boolean = false,
    val subjectsNotified: Boolean = false,
)
