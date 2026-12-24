package org.stuvvion.management.billing.application.service

import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.billing.application.port.input.ManageInvoices
import org.stuvvion.management.billing.application.port.input.ManageRates
import org.stuvvion.management.billing.application.port.input.QueryInvoices
import org.stuvvion.management.billing.application.port.input.RunBilling
import org.stuvvion.management.billing.application.port.output.InvoiceRepository
import org.stuvvion.management.billing.application.port.output.PaymentGatewayPort
import org.stuvvion.management.billing.application.port.output.SettledPayments
import org.stuvvion.management.billing.application.port.output.RateRepository
import org.stuvvion.management.billing.application.result.InvoicePage
import org.stuvvion.management.billing.application.result.InvoiceReconciliationPage
import org.stuvvion.management.billing.application.result.RunResult
import org.stuvvion.management.billing.domain.model.BillingCaller
import org.stuvvion.management.billing.domain.model.Invoice
import org.stuvvion.management.billing.domain.model.InvoiceLine
import org.stuvvion.management.billing.domain.model.InvoiceStatus
import org.stuvvion.management.billing.domain.model.LineKind
import org.stuvvion.management.billing.domain.model.Rate
import org.stuvvion.management.billing.domain.service.BillingRules
import org.stuvvion.management.entitlements.api.BillableSubscriptionsApi
import org.stuvvion.management.integrations.api.IntegrationChargesApi
import org.stuvvion.management.plans.api.PlanPricingApi
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.util.Uuid7
import org.stuvvion.management.usage.api.UsageApi
import org.stuvvion.management.usage.domain.service.UsageRules

class BillingService(
    private val invoices: InvoiceRepository,
    private val rates: RateRepository,
    private val gateway: PaymentGatewayPort,
    private val subscriptions: BillableSubscriptionsApi,
    private val pricing: PlanPricingApi,
    private val usage: UsageApi,
    private val audit: AuditRecorder,
    private val tx: TransactionRunner,
    private val clock: Clock,
    private val pageSize: Int = 200,
    private val integrationCharges: IntegrationChargesApi? = null,
    private val tax: TaxInvoicing = TaxInvoicing.Disabled,
    /** Por defecto se asume reembolsable por pasarela: ante la duda no se anula a mano. */
    private val settled: SettledPayments = SettledPayments { true },
) : RunBilling, ManageRates, ManageInvoices, QueryInvoices {

    override suspend fun run(period: String, actor: Actor, correlationId: String?, organizationId: UUID?, advance: Boolean): RunResult {
        UsageRules.parsePeriod(period)
        val (y, m) = period.split('-').map { it.toInt() }
        val start = java.time.LocalDate.of(y, m, 1).atStartOfDay().toInstant(ZoneOffset.UTC)
        val end = java.time.LocalDate.of(y, m, 1).plusMonths(1).atStartOfDay().toInstant(ZoneOffset.UTC)
        if (advance) {
            if (organizationId == null) throw InvalidInputException("an advance invoice requires an organization")
        } else if (end.isAfter(clock.instant())) throw InvalidInputException("period is not closed yet")

        var created = 0; var existing = 0; var empty = 0
        var after: UUID? = null
        while (true) {
            val page = subscriptions.billable(end, after, pageSize)
            if (page.isEmpty()) break
            for (s in page) {
                if (organizationId != null && s.organizationId != organizationId) continue
                val outcome = tx.inTransaction {
                    val price = pricing.price(s.planVersionId) ?: return@inTransaction 'E'
                    val lines = buildLines(period, s.organizationId, s.appKey, s.planVersionId, price, s.createdAt, advance)
                    if (lines.isEmpty()) return@inTransaction 'E'
                    val now = clock.instant()
                    val invoice = Invoice(
                        Uuid7.next(now), s.organizationId, s.appKey, period, s.subscriptionId, s.planVersionId,
                        InvoiceStatus.DRAFT, price.currency, BillingRules.total(lines), null, actor.id, now, now, 0, lines,
                    )
                    if (!invoices.insertIfAbsent(invoice)) return@inTransaction 'X'
                    if (!advance) usage.closePeriod(s.organizationId, s.appKey, period, actor.id)
                    audit.record(AuditRecord(actor, "billing.invoice.created", "invoice", invoice.id.toString(),
                        s.organizationId, AuditOutcome.SUCCESS, correlationId, mapOf("period" to period, "totalMinor" to invoice.totalMinor.toString())))
                    'C'
                }
                when (outcome) { 'C' -> created++; 'X' -> existing++; else -> empty++ }
            }
            after = page.last().subscriptionId
            if (page.size < pageSize) break
        }
        return RunResult(period, created, existing, empty)
    }

    private suspend fun buildLines(
        period: String, org: UUID, appKey: String, planVersionId: UUID,
        price: org.stuvvion.management.plans.api.model.PlanPrice, subscribedAt: Instant, advance: Boolean = false,
    ): List<InvoiceLine> {
        val lines = mutableListOf<InvoiceLine>()
        fun id() = Uuid7.next(clock.instant())
        val recurring = price.chargeType == "RECURRING" && price.amountMinor > 0 &&
            (price.period != "YEAR" || UsageRules.periodOf(subscribedAt).substring(5) == period.substring(5))
        if (recurring) {
            lines += InvoiceLine(id(), lines.size + 1, LineKind.RECURRING, null, "Plan (${price.period ?: "ONE_TIME"})",
                BigDecimal.ONE, price.amountMinor, price.amountMinor)
        }
        if (advance) return lines // factura anticipada: el consumo del período en curso aún no está cerrado
        val rateByMetric = rates.forPlanVersion(planVersionId)
        val totals = usage.totals(org, appKey, period)
        for (t in totals) {
            val rate = rateByMetric[t.metric]?.takeIf { it.currency == price.currency } ?: continue
            val included = t.entitlementKey?.let { price.includedByEntitlement[it] }
            val over = UsageRules.overage(t.quantity, included)
            val amount = BillingRules.overageAmountMinor(over, rate.priceMinor, rate.perUnits)
            if (over.signum() == 0 || amount == 0L) continue
            lines += InvoiceLine(id(), lines.size + 1, LineKind.OVERAGE, t.metric,
                "Excedente ${t.metric} (${rate.priceMinor}/${rate.perUnits} ${t.unit})", over, rate.priceMinor, amount)
        }
        // Cuotas recurrentes de integraciones instaladas (misma moneda que la factura; otra moneda se omite `[VERIFICAR]` multi-moneda).
        val start = java.time.LocalDate.parse("$period-01").atStartOfDay().toInstant(ZoneOffset.UTC)
        val end = java.time.LocalDate.parse("$period-01").plusMonths(1).atStartOfDay().toInstant(ZoneOffset.UTC)
        for (c in integrationCharges?.recurringCharges(org, appKey, start, end).orEmpty()) {
            if (c.currency != price.currency || c.amountMinor <= 0) continue
            lines += InvoiceLine(id(), lines.size + 1, LineKind.INTEGRATION, null, "Integración ${c.integrationKey} (mensual)",
                BigDecimal.ONE, c.amountMinor, c.amountMinor)
        }
        // Consumo de integraciones (modelo USAGE): se reutilizan los totales ya leídos.
        val consumed = totals.associate { it.metric to it.quantity }
        for (c in integrationCharges?.usageCharges(org, appKey, start, end, consumed).orEmpty()) {
            if (c.currency != price.currency || c.amountMinor <= 0 || c.quantity == null) continue
            lines += InvoiceLine(id(), lines.size + 1, LineKind.INTEGRATION, c.metric,
                "Integración ${c.integrationKey} (consumo: ${c.quantity.stripTrailingZeros().toPlainString()} ${c.unit})", c.quantity, c.unitPriceMinor ?: 0, c.amountMinor)
        }
        return lines
    }

    override suspend fun upsert(planVersionId: UUID, metric: String, currency: String, priceMinor: Long, perUnits: Long, actor: Actor, correlationId: String?): Rate {
        BillingRules.requireRate(metric, currency, priceMinor, perUnits)
        val plan = pricing.price(planVersionId) ?: throw NotFoundException("plan version")
        if (plan.currency != currency) throw InvalidInputException("currency must match the plan version")
        return tx.inTransaction {
            val now = clock.instant()
            val saved = rates.upsert(Rate(Uuid7.next(now), planVersionId, metric, currency, priceMinor, perUnits, actor.id, now, now))
            audit.record(AuditRecord(actor, "billing.rate.upserted", "rate", saved.id.toString(), null, AuditOutcome.SUCCESS, correlationId,
                mapOf("planVersionId" to planVersionId.toString(), "metric" to metric, "priceMinor" to priceMinor.toString())))
            saved
        }
    }

    override suspend fun issue(id: UUID, expectedVersion: Long, actor: Actor, correlationId: String?) =
        transition(id, expectedVersion, InvoiceStatus.ISSUED, null, actor, correlationId)

    override suspend fun pay(id: UUID, expectedVersion: Long, actor: Actor, correlationId: String?): Invoice {
        val inv = invoices.find(id, null) ?: throw NotFoundException("invoice")

        if (inv.version != expectedVersion) {
            throw ConflictException("invoice was modified concurrently")
        }

        BillingRules.requireTransition(inv.status, InvoiceStatus.PAID)

        val result = gateway.charge(inv.id.toString(), inv.organizationId, inv.totalMinor, inv.currency )

        if (!result.success) {
            throw ConflictException("payment was not authorized")
        }

        return transition(id, expectedVersion, InvoiceStatus.PAID, null, actor, correlationId)
    }

    override suspend fun void(id: UUID, expectedVersion: Long, reason: String, actor: Actor, correlationId: String?): Invoice {
        if (reason.isBlank() || reason.length > 500) throw InvalidInputException("reason is required (max 500)")
        // Cobro por pasarela aún reembolsable: se anula reembolsando (InvoiceRefundSettlement). Marcada pagada a mano, ya reembolsada
        // o fuera del plazo de reembolso: se anula aquí (la anulación no devuelve dinero).
        if (invoices.find(id, null)?.status == InvoiceStatus.PAID && settled.existsFor(id)) throw ConflictException("a paid invoice is voided by refunding its payment")
        return transition(id, expectedVersion, InvoiceStatus.VOID, reason, actor, correlationId)
    }

    private suspend fun transition(id: UUID, expectedVersion: Long, to: InvoiceStatus, reason: String?, actor: Actor, correlationId: String?): Invoice =
        tx.inTransaction {
            val inv = invoices.find(id, null) ?: throw NotFoundException("invoice")
            BillingRules.requireTransition(inv.status, to)
            if (!invoices.updateStatus(id, expectedVersion, to, reason, clock.instant())) throw ConflictException("invoice was modified concurrently")
            audit.record(AuditRecord(actor, "billing.invoice.${to.name.lowercase()}", "invoice", id.toString(), inv.organizationId,
                AuditOutcome.SUCCESS, correlationId, mapOf("from" to inv.status.name, "totalMinor" to inv.totalMinor.toString())))
            if (to == InvoiceStatus.VOID && inv.status == InvoiceStatus.PAID) tax.onRefunded(id)
            if (to == InvoiceStatus.PAID) tax.onPaid(inv, TaxInvoicing.OTHER_FINANCIAL)
            invoices.find(id, null)!!
        }

    override suspend fun list(caller: BillingCaller, organizationId: UUID, after: Pair<Instant, UUID>?, limit: Int): InvoicePage {
        authorize(caller, organizationId)
        val size = limit.coerceIn(1, 100)
        val rows = invoices.list(organizationId, caller is BillingCaller.Platform, after, size + 1)
        val items = rows.take(size)
        return InvoicePage(items, if (rows.size > size) items.last().let { it.createdAt to it.id } else null)
    }

    override suspend fun get(caller: BillingCaller, organizationId: UUID, invoiceId: UUID): Invoice {
        authorize(caller, organizationId)
        val inv = invoices.find(invoiceId, organizationId) ?: throw NotFoundException("invoice")
        if (caller is BillingCaller.Tenant && inv.status == InvoiceStatus.DRAFT) throw NotFoundException("invoice")
        return inv
    }

    override suspend fun reconcile(afterId: UUID?, limit: Int): InvoiceReconciliationPage =
        invoices.reconcile(afterId, limit)

    private fun authorize(caller: BillingCaller, organizationId: UUID) {
        if (caller is BillingCaller.Tenant && caller.organizationId != organizationId) throw NotFoundException("invoice")
    }
}
