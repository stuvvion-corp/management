package org.stuvvion.management.billing.adapter.input.web.dto.request

import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

/** [cardToken]: token que devuelve el SDK de Paymentez en el navegador (nunca el número de tarjeta). */
data class InvoiceCardPaymentRequest(
    @field:NotBlank @field:Size(max = 128) val cardToken: String,
    @field:NotBlank @field:Email @field:Size(max = 254) val payerEmail: String,
)
