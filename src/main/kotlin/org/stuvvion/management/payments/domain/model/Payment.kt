package org.stuvvion.management.payments.domain.model

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.payments.api.model.PaymentPurpose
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
) {
    val isOpen: Boolean get() = status == PaymentStatus.PENDING

    fun withSession(sessionId: String?, url: String, now: Instant): Payment {
        if (!isOpen) throw ConflictException("payment is not open")
        return copy(providerSessionId = sessionId, checkoutUrl = url, updatedAt = now)
    }

    fun settle(outcome: WebhookOutcome, reference: String?, now: Instant): Payment {
        if (!isOpen) throw ConflictException("payment is already final")
        val to = when (outcome) {
            WebhookOutcome.SUCCEEDED -> PaymentStatus.SUCCEEDED
            WebhookOutcome.EXPIRED -> PaymentStatus.EXPIRED
            WebhookOutcome.DECLINED -> throw ConflictException("a declined attempt does not settle the payment")
        }
        return copy(status = to, providerReference = reference ?: providerReference, settledAt = now, updatedAt = now)
    }

    fun cancel(now: Instant): Payment {
        if (!isOpen) throw ConflictException("payment is already final")
        return copy(status = PaymentStatus.CANCELLED, settledAt = now, updatedAt = now)
    }

    companion object {
        fun open(
            id: UUID, provider: PaymentProvider, purpose: PaymentPurpose, referenceId: UUID, organizationId: UUID,
            amountMinor: Long, currency: String, description: String, now: Instant,
        ) = Payment(id, provider, purpose, referenceId, organizationId, amountMinor, currency, description, PaymentStatus.PENDING,
            null, null, null, now, now, null, null, 0)
    }
}
