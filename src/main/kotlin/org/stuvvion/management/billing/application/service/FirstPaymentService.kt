package org.stuvvion.management.billing.application.service

import java.time.Clock
import java.util.UUID
import org.stuvvion.management.billing.application.port.input.StartFirstPayment
import org.stuvvion.management.billing.domain.model.Invoice
import org.stuvvion.management.billing.domain.model.InvoiceStatus
import org.stuvvion.management.entitlements.api.TenantSubscriptionsApi
import org.stuvvion.management.plans.api.PlanPricingApi
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.usage.domain.service.UsageRules

class FirstPaymentService(
    private val subscriptions: TenantSubscriptionsApi,
    private val pricing: PlanPricingApi,
    private val recurring: RecurringInvoices,
    private val clock: Clock,
) : StartFirstPayment {

    override suspend fun invoiceFor(organizationId: UUID, appKey: String, actor: Actor, correlationId: String?): Invoice {
        val sub = subscriptions.findLive(organizationId, appKey) ?: throw NotFoundException("subscription")
        if (sub.status != "PENDING_PAYMENT") throw ConflictException("the subscription is not waiting for its first payment")
        val price = pricing.price(sub.planVersionId) ?: throw NotFoundException("plan version")
        if (price.amountMinor <= 0) throw ConflictException("the plan has nothing to charge")

        val invoice = recurring.forPeriod(organizationId, appKey, sub.subscriptionId, price, UsageRules.periodOf(clock.instant()), actor, correlationId)
        if (invoice.status != InvoiceStatus.ISSUED) throw ConflictException("the invoice is not payable")
        return invoice
    }
}
