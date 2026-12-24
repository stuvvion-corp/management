package org.stuvvion.management.billing.application.result

/** Lo que el cliente aceptaría al pagar esta factura con renovación automática. */
data class RenewalOffer(val amountMinor: Long, val currency: String, val period: String)
