package org.stuvvion.management.billing.application.port.input

import java.util.UUID
import org.stuvvion.management.billing.domain.model.BillingCaller
import org.stuvvion.management.billing.domain.model.TaxDocument

interface QueryTaxDocuments {
    suspend fun list(caller: BillingCaller, organizationId: UUID): List<TaxDocument>
    suspend fun pdf(caller: BillingCaller, organizationId: UUID, invoiceId: UUID): ByteArray
}
