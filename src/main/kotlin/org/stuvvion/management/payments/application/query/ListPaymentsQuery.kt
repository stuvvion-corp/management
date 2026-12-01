package org.stuvvion.management.payments.application.query

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.PaymentStatus

data class ListPaymentsQuery(
    val organizationId: UUID?, val status: PaymentStatus?, val provider: PaymentProvider?, val createdBefore: Instant?,
    val cursor: PaymentCursor?, val limit: Int,
)
