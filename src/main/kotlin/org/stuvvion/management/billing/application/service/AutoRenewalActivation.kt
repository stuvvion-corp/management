package org.stuvvion.management.billing.application.service

import java.time.Clock
import java.time.temporal.ChronoUnit
import org.stuvvion.management.billing.application.port.output.AutoRenewalRepository
import org.stuvvion.management.billing.domain.model.AutoRenewalStatus
import org.stuvvion.management.billing.domain.model.Invoice
import org.stuvvion.management.billing.domain.model.LineKind
import org.stuvvion.management.entitlements.api.TenantSubscriptionsApi
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.usage.domain.service.UsageRules

/** Qué pasa con la renovación automática cuando se paga una factura: se activa, o avanza al período siguiente. Idempotente. */
class AutoRenewalActivation(private val renewals: AutoRenewalRepository, private val subscriptions: TenantSubscriptionsApi, private val clock: Clock) {

    /** [byCardToken]: la pagó la tarjeta que el cliente registró, no el modal ni un enlace. */
    suspend fun onInvoicePaid(invoice: Invoice, byCardToken: Boolean) {
        val renewal = renewals.find(invoice.subscriptionId) ?: return
        if (invoice.lines.none { it.kind == LineKind.RECURRING }) return
        val sub = subscriptions.findLive(invoice.organizationId, invoice.appKey)?.takeIf { it.subscriptionId == invoice.subscriptionId } ?: return
        val end = sub.periodEnd ?: return
        val now = clock.instant().truncatedTo(ChronoUnit.MICROS)
        val activates = byCardToken && when (renewal.status) {
            AutoRenewalStatus.PENDING -> renewal.invoiceId == invoice.id
            AutoRenewalStatus.FAILED -> true // un cobro nuestro que se dio por perdido y al final se aprobó
            else -> false
        }
        // Es la cuota del período que termina. Una suscripción que venía sin renovarse se pone al día al activar: no se cobran períodos atrasados.
        val renews = UsageRules.periodOf(end) == invoice.period
        val next = if (renews || (activates && !end.isAfter(now))) subscriptions.renewPeriod(invoice.organizationId, invoice.appKey, end, ACTOR, null).periodEnd else end
        if (next == null || !(activates || (renews && renewal.status == AutoRenewalStatus.ACTIVE))) return
        if (!renewals.save(renewal.scheduled(next, now))) throw ConflictException("the automatic renewal was modified concurrently") // el aviso se reintenta
    }

    private companion object { const val ACTOR = "billing:auto-renewal" }
}
