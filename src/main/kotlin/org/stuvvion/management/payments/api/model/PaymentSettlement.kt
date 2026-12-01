package org.stuvvion.management.payments.api.model

import java.util.UUID

/** [succeeded] false = el cobro quedó cancelado/expirado sin pago. [reference] = "<proveedor>:<id del proveedor>". */
data class PaymentSettlement(
    val paymentId: UUID,
    val purpose: PaymentPurpose,
    val referenceId: UUID,
    val organizationId: UUID,
    val succeeded: Boolean,
    val reference: String,
)
