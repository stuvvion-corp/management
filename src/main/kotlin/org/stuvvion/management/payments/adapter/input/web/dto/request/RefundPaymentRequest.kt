package org.stuvvion.management.payments.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Positive
import jakarta.validation.constraints.Size
import java.util.UUID

/** [amountMinor] opcional (por defecto, todo lo que queda). [requestKey]: clave idempotente elegida por el cliente (reintentar = misma clave). */
data class RefundPaymentRequest(
    @field:Positive val amountMinor: Long? = null,
    @field:NotBlank @field:Size(min = 5, max = 300) val reason: String? = null,
    @field:NotBlank @field:Size(min = 8, max = 100) val requestKey: String? = null,
    val approvalId: UUID? = null,
)
