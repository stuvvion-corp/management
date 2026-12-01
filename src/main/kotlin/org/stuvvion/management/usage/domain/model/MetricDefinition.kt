package org.stuvvion.management.usage.domain.model

data class MetricDefinition(
    val key: String,
    val unit: String,
    val entitlementKey: String?
)