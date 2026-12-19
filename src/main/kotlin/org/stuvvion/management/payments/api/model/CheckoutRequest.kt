package org.stuvvion.management.payments.api.model

import java.util.UUID

/** [provider] opcional (STRIPE | NUVEI); si falta se usa el proveedor por defecto. [payerEmail] se guarda solo para enviar el comprobante de pago. */
data class CheckoutRequest(
    val purpose: PaymentPurpose,
    val referenceId: UUID,
    val organizationId: UUID,
    val amountMinor: Long,
    val currency: String,
    val description: String,
    val payerEmail: String? = null,
    val provider: String? = null,
)
