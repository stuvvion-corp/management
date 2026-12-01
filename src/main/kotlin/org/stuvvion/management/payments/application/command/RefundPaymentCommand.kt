package org.stuvvion.management.payments.application.command

import java.util.UUID

data class RefundPaymentCommand(val paymentId: UUID, val amountMinor: Long?, val reason: String, val requestKey: String, val approvalId: UUID?)
