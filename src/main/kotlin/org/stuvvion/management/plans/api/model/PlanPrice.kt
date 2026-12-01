package org.stuvvion.management.plans.api.model

import java.util.UUID

data class PlanPrice(
    val planVersionId: UUID,
    val currency: String,
    val amountMinor: Long,
    val chargeType: String,
    val period: String?,
    val includedByEntitlement: Map<String, Long>,
)