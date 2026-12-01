package org.stuvvion.management.payments.application.port.output

import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.ProviderPaymentStatus

/** Consulta de estado para conciliar webhooks perdidos. Solo los proveedores con API de consulta tienen uno. */
interface PaymentStatusGateway {
    val provider: PaymentProvider

    /** @throws org.stuvvion.management.shared.domain.exception.PaymentProviderException si el proveedor no responde. */
    suspend fun fetchStatus(payment: Payment): ProviderPaymentStatus
}
