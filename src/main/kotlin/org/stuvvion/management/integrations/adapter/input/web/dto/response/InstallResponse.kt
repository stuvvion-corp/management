package org.stuvvion.management.integrations.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID

data class InstallResponse(
    val id: UUID,
    val integrationId: UUID,
    val organizationId: UUID,
    val appKey: String,
    val status: String,
    val terms: TermsResponse,
    val configRef: String?,
    val paymentReference: String?,
    val checkoutUrl: String?,
    val requestedBy: String,
    val createdAt: Instant,
    val activatedAt: Instant?,
    val disabledAt: Instant?,
    val version: Long,
)
