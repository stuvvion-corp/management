package org.stuvvion.management.billing.application.service

import java.math.BigDecimal
import java.time.Clock
import java.util.UUID
import org.stuvvion.management.billing.application.port.input.ManageInvoices
import org.stuvvion.management.billing.application.port.input.StartFirstPayment
import org.stuvvion.management.billing.application.port.output.InvoiceRepository
import org.stuvvion.management.billing.domain.model.Invoice
import org.stuvvion.management.billing.domain.model.InvoiceLine
import org.stuvvion.management.billing.domain.model.InvoiceStatus
import org.stuvvion.management.billing.domain.model.LineKind
import org.stuvvion.management.billing.domain.service.BillingRules
import org.stuvvion.management.entitlements.api.TenantSubscriptionsApi
import org.stuvvion.management.plans.api.PlanPricingApi
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.util.Uuid7
import org.stuvvion.management.usage.domain.service.UsageRules

class FirstPaymentService(
    private val invoices: InvoiceRepository,
    private val subscriptions: TenantSubscriptionsApi,
    private val pricing: PlanPricingApi,
    private val manage: ManageInvoices,
    private val clock: Clock,
) : StartFirstPayment {

    override suspend fun invoiceFor(organizationId: UUID, appKey: String, actor: Actor, correlationId: String?): Invoice {
        val sub = subscriptions.findLive(organizationId, appKey) ?: throw NotFoundException("subscription")
        if (sub.status != "PENDING_PAYMENT") throw ConflictException("the subscription is not waiting for its first payment")
        val price = pricing.price(sub.planVersionId) ?: throw NotFoundException("plan version")
        if (price.amountMinor <= 0) throw ConflictException("the plan has nothing to charge")

        val now = clock.instant()
        val period = UsageRules.periodOf(now)
        suspend fun existing() = invoices.list(organizationId, true, null, LOOKUP)
            .firstOrNull { it.subscriptionId == sub.subscriptionId && it.period == period && it.status != InvoiceStatus.VOID }
        var invoice = existing()
        if (invoice == null) {
            val line = InvoiceLine(Uuid7.next(now), 1, LineKind.RECURRING, null, "Plan (${price.period ?: "ONE_TIME"})", BigDecimal.ONE, price.amountMinor, price.amountMinor)
            val lines = listOf(line)
            invoices.insertIfAbsent(Invoice(Uuid7.next(now), organizationId, appKey, period, sub.subscriptionId, sub.planVersionId,
                InvoiceStatus.DRAFT, price.currency, BillingRules.total(lines), null, actor.id, now, now, 0, lines))
            invoice = existing() ?: throw ConflictException("the invoice could not be created")
        }
        if (invoice.status == InvoiceStatus.DRAFT) invoice = manage.issue(invoice.id, invoice.version, actor, correlationId)
        if (invoice.status != InvoiceStatus.ISSUED) throw ConflictException("the invoice is not payable")
        return invoice
    }

    private companion object { const val LOOKUP = 50 }
}
