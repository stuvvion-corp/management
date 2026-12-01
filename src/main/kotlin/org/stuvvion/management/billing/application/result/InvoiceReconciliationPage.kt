package org.stuvvion.management.billing.application.result

import java.util.UUID
import org.stuvvion.management.billing.domain.model.InvoiceDiscrepancy

data class InvoiceReconciliationPage(
    val items: List<InvoiceDiscrepancy>,
    val nextAfterId: UUID?,
    val hasMore: Boolean,
)