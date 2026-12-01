package org.stuvvion.management.usage.domain.model

import java.math.BigDecimal
import java.util.UUID

data class UsageDiscrepancy(
    val organizationId: UUID,
    val appKey: String,
    val metric: String,
    val eventsSum: BigDecimal,
    val aggregate: BigDecimal
)