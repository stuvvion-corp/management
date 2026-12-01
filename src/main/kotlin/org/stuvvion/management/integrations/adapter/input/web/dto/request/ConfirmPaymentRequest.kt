package org.stuvvion.management.integrations.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size

data class ConfirmPaymentRequest(
    @field:NotBlank @field:Size(max = 200) val reference: String?,
    @field:NotNull val expectedVersion: Long?,
)
