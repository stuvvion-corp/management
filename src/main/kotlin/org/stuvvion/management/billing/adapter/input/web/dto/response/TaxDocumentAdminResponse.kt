package org.stuvvion.management.billing.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID

data class TaxDocumentAdminResponse(
    val invoiceId: UUID, val organizationId: UUID, val status: String, val externalId: UUID?, val accessKey: String?, val attempts: Int,
    val nextAttemptAt: Instant, val lastError: String?, val createdAt: Instant, val updatedAt: Instant,
)
