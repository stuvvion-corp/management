package org.stuvvion.management.billing.adapter.input.web.dto.response

import java.util.UUID

data class InvoiceDiscrepancyResponse(
    val invoiceId: UUID,
    val totalMinor: Long,
    val linesSumMinor: Long
)