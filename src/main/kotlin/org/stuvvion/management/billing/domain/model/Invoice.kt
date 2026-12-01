package org.stuvvion.management.billing.domain.model

import java.time.Instant
import java.util.UUID

data class Invoice(
    val id: UUID,
    val organizationId: UUID,
    val appKey: String,
    val period: String,
    val subscriptionId: UUID,
    val planVersionId: UUID,
    val status: InvoiceStatus,
    val currency: String,
    val totalMinor: Long,
    val voidReason: String?,
    val createdBy: String,
    val createdAt: Instant,
    val updatedAt: Instant,
    val version: Long,
    val lines: List<InvoiceLine>,
)