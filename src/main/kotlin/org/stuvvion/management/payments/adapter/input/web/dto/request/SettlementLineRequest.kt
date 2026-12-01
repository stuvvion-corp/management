package org.stuvvion.management.payments.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Positive
import jakarta.validation.constraints.Size
import java.time.Instant

data class SettlementLineRequest(
    @field:NotBlank @field:Size(max = 200) val providerReference: String,
    @field:Positive val amountMinor: Long,
    @field:NotBlank @field:Size(min = 3, max = 3) val currency: String,
    val occurredAt: Instant? = null,
)
