package org.stuvvion.management.billing.domain.model

import java.math.BigDecimal
import java.util.UUID

data class InvoiceLine(
    val id: UUID,
    val lineNo: Int,
    val kind: LineKind,
    val metric: String?,
    val description: String,
    val quantity: BigDecimal,
    val unitPriceMinor: Long,
    val amountMinor: Long,
)