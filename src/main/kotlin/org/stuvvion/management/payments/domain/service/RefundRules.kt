package org.stuvvion.management.payments.domain.service

import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentStatus
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException

object RefundRules {
    /** Importe a reembolsar: el pedido o, si falta, todo lo que queda. Nunca supera lo cobrado menos lo ya reembolsado/en curso. */
    fun resolveAmount(payment: Payment, requested: Long?, alreadyRefundedMinor: Long): Long {
        if (payment.status != PaymentStatus.SUCCEEDED) throw ConflictException("only a succeeded payment can be refunded")
        val remaining = payment.amountMinor - alreadyRefundedMinor
        if (remaining <= 0) throw ConflictException("payment is already fully refunded")
        val amount = requested ?: remaining
        if (amount <= 0) throw InvalidInputException("amount must be positive")
        if (amount > remaining) throw ConflictException("amount exceeds the refundable balance")
        return amount
    }

    fun requireReason(reason: String): String {
        val r = reason.trim()
        if (r.length < 5 || r.length > 300) throw InvalidInputException("reason is required (5-300 characters)")
        return r
    }

    fun requireKey(key: String): String {
        val k = key.trim()
        if (k.length !in 8..100 || !k.all { it.isLetterOrDigit() || it == '-' || it == '_' }) throw InvalidInputException("requestKey must be 8-100 chars [A-Za-z0-9_-]")
        return k
    }
}
