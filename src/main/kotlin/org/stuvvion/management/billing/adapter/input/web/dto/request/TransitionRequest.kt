package org.stuvvion.management.billing.adapter.input.web.dto.request

import jakarta.validation.constraints.Min
import jakarta.validation.constraints.Size

data class TransitionRequest(
    @field:Min(0) val expectedVersion: Long,
    @field:Size(max = 500) val reason: String? = null
)