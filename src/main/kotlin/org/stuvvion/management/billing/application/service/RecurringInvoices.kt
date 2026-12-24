package org.stuvvion.management.billing.application.service

import java.math.BigDecimal
import java.time.Clock
import java.util.UUID
import org.stuvvion.management.billing.application.port.input.ManageInvoices
import org.stuvvion.management.billing.application.port.output.InvoiceRepository
import org.stuvvion.management.billing.domain.model.Invoice
import org.stuvvion.management.billing.domain.model.InvoiceLine
import org.stuvvion.management.billing.domain.model.InvoiceStatus
import org.stuvvion.management.billing.domain.model.LineKind
import org.stuvvion.management.billing.domain.service.BillingRules
import org.stuvvion.management.plans.api.model.PlanPrice
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.util.Uuid7

/** Factura de la cuota de una suscripción, por adelantado. Idempotente por período. */
class RecurringInvoices(private val invoices: InvoiceRepository, private val manage: ManageInvoices, private val clock: Clock) {

    /** La factura del [period], creada y emitida si hacía falta. Puede venir ya pagada. */
    suspend fun forPeriod(organizationId: UUID, appKey: String, subscriptionId: UUID, price: PlanPrice, period: String, actor: Actor, correlationId: String?): Invoice {
        suspend fun existing() = invoices.list(organizationId, true, null, LOOKUP)
            .firstOrNull { it.subscriptionId == subscriptionId && it.period == period && it.status != InvoiceStatus.VOID }
        val invoice = existing() ?: run {
            val now = clock.instant()
            val lines = listOf(InvoiceLine(Uuid7.next(now), 1, LineKind.RECURRING, null, "Plan (${price.period ?: "ONE_TIME"})", BigDecimal.ONE, price.amountMinor, price.amountMinor))
            invoices.insertIfAbsent(Invoice(Uuid7.next(now), organizationId, appKey, period, subscriptionId, price.planVersionId,
                InvoiceStatus.DRAFT, price.currency, BillingRules.total(lines), null, actor.id, now, now, 0, lines))
            existing() ?: throw ConflictException("the invoice could not be created")
        }
        return if (invoice.status == InvoiceStatus.DRAFT) manage.issue(invoice.id, invoice.version, actor, correlationId) else invoice
    }

    private companion object { const val LOOKUP = 50 }
}
