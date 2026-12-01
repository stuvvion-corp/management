package org.stuvvion.management.usage.domain.model

import java.math.BigDecimal

data class UsageTotal(
    val metric: String,
    val unit: String,
    val quantity: BigDecimal,
    val entitlementKey: String?
)