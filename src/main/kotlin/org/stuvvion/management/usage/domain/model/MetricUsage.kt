package org.stuvvion.management.usage.domain.model

import java.math.BigDecimal

data class MetricUsage(
    val metric: String,
    val unit: String,
    val quantity: BigDecimal,
    val included: Long?,
    val overage: BigDecimal
)