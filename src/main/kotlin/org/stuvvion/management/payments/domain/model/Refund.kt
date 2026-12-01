package org.stuvvion.management.payments.domain.model

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.shared.domain.exception.ConflictException

data class Refund(
    val id: UUID,
    val paymentId: UUID,
    val organizationId: UUID,
    val amountMinor: Long,
    val currency: String,
    val reason: String,
    val status: RefundStatus,
    /** Clave de idempotencia elegida por quien solicita; (paymentId, requestKey) es único. */
    val requestKey: String,
    val providerRefundId: String?,
    val failureReason: String?,
    val requestedBy: String,
    val approvalId: UUID?,
    val createdAt: Instant,
    val updatedAt: Instant,
    val version: Long,
) {
    val isFinal: Boolean get() = status == RefundStatus.SUCCEEDED || status == RefundStatus.FAILED

    fun succeed(providerRefundId: String?, now: Instant): Refund {
        if (isFinal) throw ConflictException("refund is already final")
        return copy(status = RefundStatus.SUCCEEDED, providerRefundId = providerRefundId ?: this.providerRefundId, failureReason = null, updatedAt = now)
    }

    fun fail(reason: String, now: Instant): Refund {
        if (isFinal) throw ConflictException("refund is already final")
        return copy(status = RefundStatus.FAILED, failureReason = reason.take(100), updatedAt = now)
    }

    fun requireManual(now: Instant): Refund {
        if (isFinal) throw ConflictException("refund is already final")
        return copy(status = RefundStatus.MANUAL_REQUIRED, updatedAt = now)
    }

    fun withProviderId(id: String, now: Instant): Refund = copy(providerRefundId = id, updatedAt = now)

    companion object {
        fun request(
            id: UUID, payment: Payment, amountMinor: Long, reason: String, requestKey: String, requestedBy: String, approvalId: UUID?, now: Instant,
        ) = Refund(id, payment.id, payment.organizationId, amountMinor, payment.currency, reason, RefundStatus.PENDING, requestKey, null, null, requestedBy, approvalId, now, now, 0)
    }
}
