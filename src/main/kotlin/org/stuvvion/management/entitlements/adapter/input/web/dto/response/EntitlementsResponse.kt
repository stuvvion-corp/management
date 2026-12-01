package org.stuvvion.management.entitlements.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID

data class EntitlementsResponse(
    val organizationId: UUID,
    val appKey: String,
    val planKey: String,
    val planVersion: Int,
    val status: String,
    val periodEnd: Instant?,
    val trialEnd: Instant?,
    val cancelAtPeriodEnd: Boolean,
    val grants: List<EntitlementGrantResponse>,
    val snapshotVersion: String,
    val computedAt: Instant,
    val validUntil: Instant,
)