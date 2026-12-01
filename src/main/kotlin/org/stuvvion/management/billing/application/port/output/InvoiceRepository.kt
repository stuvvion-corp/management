package org.stuvvion.management.billing.application.port.output

import org.stuvvion.management.billing.application.result.InvoiceReconciliationPage
import java.time.Instant
import java.util.UUID
import org.stuvvion.management.billing.domain.model.Invoice
import org.stuvvion.management.billing.domain.model.InvoiceStatus

interface InvoiceRepository {
    suspend fun insertIfAbsent(invoice: Invoice): Boolean
    suspend fun find(id: UUID, organizationId: UUID?): Invoice?
    suspend fun list(organizationId: UUID, includeDraft: Boolean, after: Pair<Instant, UUID>?, limit: Int): List<Invoice>
    suspend fun updateStatus(id: UUID, expectedVersion: Long, to: InvoiceStatus, voidReason: String?, now: Instant): Boolean
    suspend fun reconcile(afterId: UUID? = null, limit: Int = 200): InvoiceReconciliationPage
}
