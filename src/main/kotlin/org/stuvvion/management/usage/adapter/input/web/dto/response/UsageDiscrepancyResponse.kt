package org.stuvvion.management.usage.adapter.input.web.dto.response

import java.math.BigDecimal
import java.util.UUID

data class UsageDiscrepancyResponse(
    val organizationId: UUID,
    val appKey: String,
    val metric: String,
    val eventsSum: BigDecimal,
    val aggregate: BigDecimal
)