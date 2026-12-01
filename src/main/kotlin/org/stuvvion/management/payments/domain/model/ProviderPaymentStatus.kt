package org.stuvvion.management.payments.domain.model

/** Estado de un cobro según el proveedor (conciliación). */
sealed interface ProviderPaymentStatus {
    data class Paid(val reference: String?, val amountMinor: Long?, val currency: String?) : ProviderPaymentStatus
    data object Expired : ProviderPaymentStatus
    data object Open : ProviderPaymentStatus
}
