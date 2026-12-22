package org.stuvvion.management.billing.adapter.input.web.dto.response

import java.util.UUID

data class InvoiceResponse(
    val id: UUID,
    val organizationId: UUID,
    val appKey: String,
    val period: String,
    val status: String,
    val currency: String,
    val totalMinor: Long,
    val version: Long,
    val lines: List<InvoiceLineResponse>,
)