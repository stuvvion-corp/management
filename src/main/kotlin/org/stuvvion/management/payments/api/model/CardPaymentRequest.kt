package org.stuvvion.management.payments.api.model

import java.util.UUID

/** Cobro directo con tarjeta tokenizada ([cardToken] viene del SDK de Paymentez en el navegador). */
data class CardPaymentRequest(
    val purpose: PaymentPurpose,
    val referenceId: UUID,
    val organizationId: UUID,
    val amountMinor: Long,
    val currency: String,
    val description: String,
    val payerEmail: String,
    val cardToken: String,
    val userId: String,
    val provider: String? = null,
)

/** [status]: SUCCEEDED | DECLINED | PENDING. */
data class CardPaymentResult(val paymentId: UUID, val provider: String, val status: String, val message: String?)
