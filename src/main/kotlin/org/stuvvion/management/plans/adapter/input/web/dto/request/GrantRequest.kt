package org.stuvvion.management.plans.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class GrantRequest(
    @field:NotBlank @field:Size(max = 100) val key: String,
    val intValue: Long? = null,
    val boolValue: Boolean? = null,
)