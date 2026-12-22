package org.stuvvion.management.payments.adapter.input.web.mapper

import org.stuvvion.management.payments.adapter.input.web.dto.response.PaymentResponse
import org.stuvvion.management.payments.adapter.input.web.dto.response.ReconcileResponse
import org.stuvvion.management.payments.adapter.input.web.dto.response.RefundResponse
import org.stuvvion.management.payments.application.result.ReconcileResult
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.Refund

fun Payment.toResponse(refundedMinor: Long = 0) = PaymentResponse(id, provider.name, purpose.name, referenceId, organizationId, amountMinor, currency, status.name, providerReference, createdAt, settledAt, notifiedAt, refundedMinor)

fun Refund.toResponse() = RefundResponse(id, paymentId, amountMinor, currency, reason, status.name, providerRefundId, failureReason, requestedBy, createdAt, updatedAt)

fun ReconcileResult.toResponse() = ReconcileResponse(checked, settled, expired, refundsUpdated, unsupported)
