package org.stuvvion.management.usage.domain.model

import java.util.UUID

data class UsageSummary(
    val organizationId: UUID,
    val appKey: String,
    val period: String,
    val metrics: List<MetricUsage>
)