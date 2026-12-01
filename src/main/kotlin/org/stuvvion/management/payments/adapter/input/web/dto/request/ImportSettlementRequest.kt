package org.stuvvion.management.payments.adapter.input.web.dto.request

import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Positive
import jakarta.validation.constraints.Size
import java.time.Instant
import org.stuvvion.management.payments.domain.model.PaymentProvider

data class ImportSettlementRequest(
    val provider: PaymentProvider,
    val periodFrom: Instant,
    val periodTo: Instant,
    @field:NotEmpty @field:Size(max = 5000) @field:Valid val lines: List<SettlementLineRequest>,
)
