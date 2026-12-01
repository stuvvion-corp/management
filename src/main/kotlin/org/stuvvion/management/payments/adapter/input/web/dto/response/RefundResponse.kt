package org.stuvvion.management.payments.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID

data class RefundResponse(
    val id: UUID, val paymentId: UUID, val amountMinor: Long, val currency: String, val reason: String, val status: String,
    val providerRefundId: String?, val failureReason: String?, val requestedBy: String, val createdAt: Instant, val updatedAt: Instant,
)
