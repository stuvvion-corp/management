package org.stuvvion.management.entitlements.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID

data class SubscriptionResponse(
    val id: UUID,
    val organizationId: UUID,
    val appKey: String,
    val planVersionId: UUID,
    val status: String,
    val periodStart: Instant,
    val periodEnd: Instant?,
    val trialEnd: Instant?,
    val cancelAtPeriodEnd: Boolean,
    val pendingPlanVersionId: UUID?,
    val createdAt: Instant,
    val updatedAt: Instant,
    val version: Long,
)