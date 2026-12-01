package org.stuvvion.management.billing.application.port.input

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.billing.application.result.InvoicePage
import org.stuvvion.management.billing.application.result.InvoiceReconciliationPage
import org.stuvvion.management.billing.domain.model.BillingCaller
import org.stuvvion.management.billing.domain.model.Invoice

interface QueryInvoices {
    suspend fun list(caller: BillingCaller, organizationId: UUID, after: Pair<Instant, UUID>?, limit: Int): InvoicePage

    suspend fun get(caller: BillingCaller, organizationId: UUID, invoiceId: UUID): Invoice

    suspend fun reconcile(afterId: UUID? = null, limit: Int = 200): InvoiceReconciliationPage
}
