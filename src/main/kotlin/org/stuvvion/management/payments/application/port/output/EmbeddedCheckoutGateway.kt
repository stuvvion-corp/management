package org.stuvvion.management.payments.application.port.output

import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.ProviderPaymentStatus

/** Formulario de pago del proveedor abierto como modal en nuestra página: los datos de la tarjeta nunca pasan por STUVVION. */
interface EmbeddedCheckoutGateway {
    val provider: PaymentProvider
    /** stg | prod: ambiente en el que existe la referencia. */
    val environment: String

    /** @throws org.stuvvion.management.shared.domain.exception.PaymentProviderException si el proveedor no responde o rechaza. */
    suspend fun createReference(payment: Payment, userId: String, payerEmail: String): String

    /** Estado de la transacción que informó el navegador. Una transacción de otro cobro cuenta como [ProviderPaymentStatus.Open]. */
    suspend fun fetchTransaction(payment: Payment, transactionId: String): ProviderPaymentStatus
}
