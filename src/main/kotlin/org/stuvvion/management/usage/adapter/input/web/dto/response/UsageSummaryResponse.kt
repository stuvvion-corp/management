package org.stuvvion.management.usage.adapter.input.web.dto.response

import java.util.UUID

data class UsageSummaryResponse(
    val organizationId: UUID,
    val appKey: String,
    val period: String,
    val metrics: List<MetricUsageResponse>
)