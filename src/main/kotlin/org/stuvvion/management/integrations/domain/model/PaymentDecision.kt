package org.stuvvion.management.integrations.domain.model

sealed interface PaymentDecision {
    /** Pago/autorización ya confirmada por el proveedor. */
    data class Authorized(val reference: String) : PaymentDecision
    /** Queda a la espera de confirmación (manual o asíncrona del proveedor). */
    data class Pending(val reference: String?, val checkoutUrl: String? = null) : PaymentDecision
    data class Declined(val reason: String) : PaymentDecision
}
