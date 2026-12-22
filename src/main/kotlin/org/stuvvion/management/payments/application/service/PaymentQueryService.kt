package org.stuvvion.management.payments.application.service

import java.util.UUID
import org.stuvvion.management.payments.application.port.input.QueryPayments
import org.stuvvion.management.payments.application.port.output.PaymentRepository
import org.stuvvion.management.payments.application.port.output.RefundRepository
import org.stuvvion.management.payments.application.query.ListPaymentsQuery
import org.stuvvion.management.payments.application.query.PaymentCursor
import org.stuvvion.management.payments.application.result.PaymentPage
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.Refund
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.NotFoundException

class PaymentQueryService(private val payments: PaymentRepository, private val refunds: RefundRepository) : QueryPayments {
    override suspend fun list(query: ListPaymentsQuery): PaymentPage {
        if (query.limit !in 1..100) throw InvalidInputException("limit must be between 1 and 100")
        val rows = payments.list(query.copy(limit = query.limit + 1))
        val items = rows.take(query.limit)
        return PaymentPage(items, if (rows.size > query.limit) items.last().let { PaymentCursor(it.createdAt, it.id) } else null)
    }

    override suspend fun get(id: UUID): Payment = payments.findById(id) ?: throw NotFoundException("payment")

    override suspend fun refundedTotals(paymentIds: Collection<UUID>): Map<UUID, Long> = refunds.refundedTotals(paymentIds)

    override suspend fun refunds(paymentId: UUID): List<Refund> {
        get(paymentId)
        return refunds.listForPayment(paymentId)
    }
}
