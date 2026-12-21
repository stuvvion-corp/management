package org.stuvvion.management.payments.application.port.output

import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.application.result.CardChargeResult

/** Cobro directo con un token de tarjeta generado en el navegador (el número de tarjeta nunca llega a nuestros servidores). */
interface CardChargeGateway {
    val provider: PaymentProvider

    /** @throws org.stuvvion.management.shared.domain.exception.PaymentProviderException si el proveedor no responde. */
    suspend fun charge(payment: Payment, cardToken: String, userId: String, payerEmail: String): CardChargeResult
}
