package org.stuvvion.management.usage.adapter.input.web.dto.response

import java.math.BigDecimal

data class MetricUsageResponse(
    val metric: String,
    val unit: String,
    val quantity: BigDecimal,
    val included: Long?,
    val overage: BigDecimal
)