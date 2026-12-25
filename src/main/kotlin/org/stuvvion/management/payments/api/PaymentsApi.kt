package org.stuvvion.management.payments.api

import org.stuvvion.management.payments.api.model.SavedCardInfo
import java.util.UUID
import org.stuvvion.management.payments.api.model.CardPaymentRequest
import org.stuvvion.management.payments.api.model.CardPaymentResult
import org.stuvvion.management.payments.api.model.CheckoutRequest
import org.stuvvion.management.payments.api.model.CheckoutSession
import org.stuvvion.management.payments.api.model.EmbeddedCheckout
import org.stuvvion.management.payments.api.model.PaymentPurpose

/** Contrato para que otros contextos inicien un cobro en línea (Stripe/Nuvei) sin conocer al proveedor. */
interface PaymentsApi {
    /**
     * ¿Hay un cobro que todavía se puede devolver por la pasarela? Aprobado desde [refundableSince] y sin reembolso total, o con un
     * reembolso en curso. Un cobro ya devuelto por completo, o fuera del plazo de reembolso, no cuenta.
     */
    suspend fun hasRefundablePayment(purpose: PaymentPurpose, referenceId: UUID, refundableSince: java.time.Instant): Boolean

    /** Idempotente por (purpose, referenceId): si ya hay un cobro abierto igual, devuelve el mismo enlace. */
    suspend fun startCheckout(request: CheckoutRequest): CheckoutSession

    /** Cobra una tarjeta tokenizada. Un rechazo deja el cobro abierto para reintentar con otra tarjeta; PENDING lo resuelve el webhook. */
    suspend fun startCardPayment(request: CardPaymentRequest): CardPaymentResult

    /** Prepara el modal de pago del proveedor. Se puede repetir: cada llamada da una referencia nueva del mismo cobro. */
    suspend fun startEmbeddedCheckout(request: CheckoutRequest): EmbeddedCheckout

    /** ¿Hay un cobro con tarjeta enviado cuyo resultado aún se desconoce? Cobrar de nuevo podría duplicarlo. */
    /** Datos visibles de una tarjeta guardada, o null si el procesador no la devuelve ahora. */
    suspend fun describeSavedCard(userId: String, cardToken: String): SavedCardInfo? = null

    suspend fun hasUnresolvedCardPayment(purpose: PaymentPurpose, referenceId: UUID): Boolean
}
