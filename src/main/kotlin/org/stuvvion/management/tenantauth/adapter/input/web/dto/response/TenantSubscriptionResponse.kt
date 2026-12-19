package org.stuvvion.management.tenantauth.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID

data class TenantSubscriptionResponse(
    val subscriptionId: UUID, val planVersionId: UUID, val status: String, val periodEnd: Instant?, val trialEnd: Instant?, val cancelAtPeriodEnd: Boolean, val pendingPlanVersionId: UUID? = null,
)
