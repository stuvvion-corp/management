package org.stuvvion.management.payments.application.port.input

import java.util.UUID
import org.stuvvion.management.payments.api.model.CardPaymentResult
import org.stuvvion.management.payments.api.model.ThreeDsStep

/** Lo que el cliente termina desde su navegador. El resultado siempre se consulta al proveedor: lo que diga el navegador no basta. */
interface CompletePayment {
    /** Sigue la autenticación 3DS en el paso [step]; [cres] es la respuesta del banco al reto. */
    suspend fun continueAuthentication(organizationId: UUID, paymentId: UUID, step: ThreeDsStep, cres: String?): CardPaymentResult

    /** Confirma un pago hecho en el modal sin esperar al webhook. */
    suspend fun confirmEmbedded(organizationId: UUID, paymentId: UUID, transactionId: String): CardPaymentResult
}
