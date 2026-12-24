package org.stuvvion.management.payments.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

/** [transactionId]: id de la transacción que el modal de Nuvei informa al navegador. */
data class ConfirmPaymentRequest(@field:NotBlank @field:Size(max = 64) val transactionId: String)
