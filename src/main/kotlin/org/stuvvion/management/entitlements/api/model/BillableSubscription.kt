package org.stuvvion.management.entitlements.api.model

import java.time.Instant
import java.util.UUID

data class BillableSubscription(
    val subscriptionId: UUID,
    val organizationId: UUID,
    val appKey: String,
    val planVersionId: UUID,
    val createdAt: Instant
)