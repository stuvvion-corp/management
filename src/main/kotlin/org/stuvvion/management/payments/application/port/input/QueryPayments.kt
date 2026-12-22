package org.stuvvion.management.payments.application.port.input

import java.util.UUID
import org.stuvvion.management.payments.application.query.ListPaymentsQuery
import org.stuvvion.management.payments.application.result.PaymentPage
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.Refund

interface QueryPayments {
    suspend fun list(query: ListPaymentsQuery): PaymentPage
    suspend fun get(id: UUID): Payment
    suspend fun refunds(paymentId: UUID): List<Refund>
    suspend fun refundedTotals(paymentIds: Collection<UUID>): Map<UUID, Long>
}
