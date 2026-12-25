package org.stuvvion.management.payments.application.port.output

import org.stuvvion.management.payments.api.model.ThreeDsBrowser
import org.stuvvion.management.payments.api.model.ThreeDsStep
import org.stuvvion.management.payments.api.model.SavedCardInfo
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.application.result.CardChargeResult

/** Cobro directo con un token de tarjeta generado en el navegador (el número de tarjeta nunca llega a nuestros servidores). */
interface CardChargeGateway {
    val provider: PaymentProvider

    /**
     * @throws org.stuvvion.management.shared.domain.exception.PaymentNotSentException si la petición no llegó a salir: es seguro repetirla.
     * @throws org.stuvvion.management.shared.domain.exception.PaymentProviderException si el resultado es desconocido: el cobro pudo haberse hecho.
     */
    suspend fun charge(payment: Payment, cardToken: String, userId: String, payerEmail: String, threeDs: ThreeDsBrowser? = null): CardChargeResult

    /** Datos visibles de la tarjeta de ese token, o null si no se pueden leer. No lanza. */
    suspend fun describe(userId: String, cardToken: String): SavedCardInfo? = null

    /** Sigue la autenticación 3DS de [Payment.cardAttemptReference]. @throws org.stuvvion.management.shared.domain.exception.PaymentProviderException si el resultado es desconocido. */
    suspend fun continueAuthentication(payment: Payment, userId: String, step: ThreeDsStep, cres: String?): CardChargeResult
}
