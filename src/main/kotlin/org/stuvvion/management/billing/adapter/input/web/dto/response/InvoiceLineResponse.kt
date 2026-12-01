package org.stuvvion.management.billing.adapter.input.web.dto.response

import java.math.BigDecimal

data class InvoiceLineResponse(
    val description: String,
    val quantity: BigDecimal,
    val unitPriceMinor: Long,
    val amountMinor: Long
)