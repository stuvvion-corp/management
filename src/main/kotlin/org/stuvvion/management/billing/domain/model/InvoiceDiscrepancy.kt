package org.stuvvion.management.billing.domain.model

import java.util.UUID

data class InvoiceDiscrepancy(
    val invoiceId: UUID,
    val totalMinor: Long,
    val linesSumMinor: Long
)