package org.stuvvion.management.payments.application.port.output

import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.ProviderRefundResult
import org.stuvvion.management.payments.domain.model.Refund

/** Reembolso automático en el proveedor. Los proveedores sin gateway pasan a MANUAL_REQUIRED. */
interface RefundGateway {
    val provider: PaymentProvider

    /** false si este cobro no se puede reembolsar automáticamente (p. ej. falta la referencia del proveedor). */
    fun supports(payment: Payment): Boolean

    /** Idempotente en el proveedor (clave = id del reembolso). @throws org.stuvvion.management.shared.domain.exception.PaymentProviderException si el resultado es desconocido. */
    suspend fun refund(payment: Payment, refund: Refund): ProviderRefundResult

    suspend fun fetchRefund(providerRefundId: String): ProviderRefundResult
}
