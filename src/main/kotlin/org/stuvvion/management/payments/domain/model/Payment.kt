package org.stuvvion.management.payments.domain.model

import java.time.Duration
import java.time.Instant
import java.util.UUID
import org.stuvvion.management.payments.api.model.PaymentPurpose
import org.stuvvion.management.payments.api.model.ThreeDsStep
import org.stuvvion.management.shared.domain.exception.ConflictException

data class Payment(
    val id: UUID,
    val provider: PaymentProvider,
    val purpose: PaymentPurpose,
    val referenceId: UUID,
    val organizationId: UUID,
    val amountMinor: Long,
    val currency: String,
    val description: String,
    val status: PaymentStatus,
    val providerSessionId: String?,
    val providerReference: String?,
    val checkoutUrl: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
    val settledAt: Instant?,
    val notifiedAt: Instant?,
    val version: Long,
    /** Correo del pagador: solo para enviar el comprobante. */
    val payerEmail: String? = null,
    /** Código de autorización que devuelve el proveedor al aprobar (Nuvei lo exige en el comprobante). */
    val authorizationCode: String? = null,
    val receiptSentAt: Instant? = null,
    /** Intento con tarjeta enviado al proveedor y sin resultado definitivo: mientras exista no se admite otro intento (evita el doble cobro). */
    val cardAttemptAt: Instant? = null,
    /** Id de la transacción de ese intento, si el proveedor llegó a informarlo. */
    val cardAttemptReference: String? = null,
    /** Paso 3DS que el titular tiene pendiente. Sin él el proveedor no aprueba nada: si lo abandona, puede empezar otro intento. */
    val cardAuthentication: ThreeDsStep? = null,
) {
    val isOpen: Boolean get() = status == PaymentStatus.PENDING

    fun withSession(sessionId: String?, url: String, now: Instant): Payment {
        if (!isOpen) throw ConflictException("payment is not open")
        return copy(providerSessionId = sessionId, checkoutUrl = url, updatedAt = now)
    }

    /** Reserva el cobro para un único intento con tarjeta. Un intento anterior sin resultado bloquea durante [hold]. */
    fun beginCardAttempt(now: Instant, hold: Duration): Payment {
        if (!isOpen) throw ConflictException("payment is not open")
        if (isCardAttemptInProgress(now, hold)) throw ConflictException("a card payment for this item is still being confirmed")
        return copy(cardAttemptAt = now, cardAttemptReference = null, cardAuthentication = null, updatedAt = now)
    }

    fun isCardAttemptInProgress(now: Instant, hold: Duration): Boolean =
        cardAuthentication == null && cardAttemptAt?.let { now.isBefore(it.plus(hold)) } ?: false

    /** Hay un intento enviado que el proveedor aún podría aprobar, sin importar cuánto hace. */
    val hasUnresolvedCardAttempt: Boolean get() = isOpen && cardAttemptAt != null && cardAuthentication == null

    fun withCardAttemptReference(reference: String, now: Instant): Payment = copy(cardAttemptReference = reference, updatedAt = now)

    fun awaitingAuthentication(step: ThreeDsStep, reference: String, now: Instant): Payment =
        copy(cardAttemptReference = reference, cardAuthentication = step, updatedAt = now)

    /** El titular respondió el paso [step]: desde aquí el proveedor ya puede aprobar, y el intento vuelve a bloquear. */
    fun resumeAuthentication(step: ThreeDsStep, now: Instant): Payment {
        if (!isOpen) throw ConflictException("payment is not open")
        if (cardAuthentication != step || cardAttemptReference == null) throw ConflictException("the payment is not waiting for that authentication step")
        return copy(cardAttemptAt = now, cardAuthentication = null, updatedAt = now)
    }

    /** ¿La transacción [reference] es la del intento con tarjeta tokenizada? (no la del modal ni la de un enlace) */
    fun isCardAttempt(reference: String?): Boolean = cardAttemptAt != null && (cardAttemptReference == null || cardAttemptReference == reference)

    /** El intento terminó sin cobrar: el cliente puede volver a intentarlo. */
    fun endCardAttempt(now: Instant): Payment = copy(cardAttemptAt = null, cardAttemptReference = null, cardAuthentication = null, updatedAt = now)

    fun settle(outcome: WebhookOutcome, reference: String?, now: Instant, authorizationCode: String? = null): Payment {
        if (!isOpen) throw ConflictException("payment is already final")
        val to = when (outcome) {
            WebhookOutcome.SUCCEEDED -> PaymentStatus.SUCCEEDED
            WebhookOutcome.EXPIRED -> PaymentStatus.EXPIRED
            WebhookOutcome.DECLINED, WebhookOutcome.REVERSED -> throw ConflictException("a declined or reversed attempt does not settle the payment")
        }
        return copy(status = to, providerReference = reference ?: providerReference, authorizationCode = authorizationCode ?: this.authorizationCode, settledAt = now, updatedAt = now)
    }

    fun cancel(now: Instant): Payment {
        if (!isOpen) throw ConflictException("payment is already final")
        return copy(status = PaymentStatus.CANCELLED, settledAt = now, updatedAt = now)
    }

    companion object {
        fun open(
            id: UUID, provider: PaymentProvider, purpose: PaymentPurpose, referenceId: UUID, organizationId: UUID,
            amountMinor: Long, currency: String, description: String, now: Instant, payerEmail: String? = null,
        ) = Payment(id, provider, purpose, referenceId, organizationId, amountMinor, currency, description, PaymentStatus.PENDING,
            null, null, null, now, now, null, null, 0, payerEmail)
    }
}
