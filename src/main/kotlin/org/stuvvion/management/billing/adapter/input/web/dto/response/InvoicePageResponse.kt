package org.stuvvion.management.billing.adapter.input.web.dto.response

data class InvoicePageResponse(
    val items: List<InvoiceResponse>,
    val nextCursor: String?
)