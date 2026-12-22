package org.stuvvion.management.support

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.billing.application.port.output.InvoiceRepository
import org.stuvvion.management.billing.application.port.output.RateRepository
import org.stuvvion.management.billing.application.result.InvoiceReconciliationPage
import org.stuvvion.management.billing.domain.model.Invoice
import org.stuvvion.management.billing.domain.model.InvoiceDiscrepancy
import org.stuvvion.management.billing.domain.model.InvoiceStatus
import org.stuvvion.management.billing.domain.model.Rate

internal class FakeInvoices : InvoiceRepository, RateRepository {
    val invoices = LinkedHashMap<UUID, Invoice>()
    val rates = HashMap<Pair<UUID, String>, Rate>()
    override suspend fun upsert(rate: Rate): Rate { rates[rate.planVersionId to rate.metric] = rate; return rate }
    override suspend fun forPlanVersion(planVersionId: UUID) = rates.filterKeys { it.first == planVersionId }.mapKeys { it.key.second }
    override suspend fun insertIfAbsent(invoice: Invoice): Boolean {
        if (invoices.values.any { it.organizationId == invoice.organizationId && it.appKey == invoice.appKey && it.period == invoice.period && it.status != InvoiceStatus.VOID }) return false
        invoices[invoice.id] = invoice; return true
    }
    override suspend fun find(id: UUID, organizationId: UUID?) = invoices[id]?.takeIf { organizationId == null || it.organizationId == organizationId }
    override suspend fun list(organizationId: UUID, includeDraft: Boolean, after: Pair<Instant, UUID>?, limit: Int) =
        invoices.values.filter { it.organizationId == organizationId && (includeDraft || it.status != InvoiceStatus.DRAFT) }.take(limit)
    override suspend fun updateStatus(id: UUID, expectedVersion: Long, to: InvoiceStatus, voidReason: String?, now: Instant): Boolean {
        val inv = invoices[id] ?: return false
        if (inv.version != expectedVersion) return false
        invoices[id] = inv.copy(status = to, version = inv.version + 1, voidReason = voidReason ?: inv.voidReason); return true
    }
    override suspend fun reconcile(afterId: UUID?, limit: Int) =
        InvoiceReconciliationPage(items = emptyList(), nextAfterId = null, hasMore = false)
}
