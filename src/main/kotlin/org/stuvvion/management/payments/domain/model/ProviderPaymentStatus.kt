package org.stuvvion.management.payments.domain.model

/** Estado de un cobro según el proveedor (conciliación). */
sealed interface ProviderPaymentStatus {
    data class Paid(val reference: String?, val amountMinor: Long?, val currency: String?, val authorizationCode: String? = null) : ProviderPaymentStatus
    /** El intento fue rechazado; el cobro sigue abierto. */
    data class Declined(val reference: String?) : ProviderPaymentStatus
    data object Expired : ProviderPaymentStatus
    data object Open : ProviderPaymentStatus
}
