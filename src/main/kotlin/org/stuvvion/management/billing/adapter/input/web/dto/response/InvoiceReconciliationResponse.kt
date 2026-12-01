package org.stuvvion.management.billing.adapter.input.web.dto.response

import java.util.UUID

data class InvoiceReconciliationResponse(
    val items: List<InvoiceDiscrepancyResponse>,
    val nextAfterId: UUID?,
    val hasMore: Boolean,
)