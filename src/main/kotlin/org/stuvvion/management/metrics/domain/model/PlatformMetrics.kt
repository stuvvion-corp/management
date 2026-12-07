package org.stuvvion.management.metrics.domain.model

import java.math.BigDecimal
import java.time.Instant

/** Sections of the summary; each one is returned only if the caller holds the matching scope. */
enum class MetricsSection { ORGANIZATIONS, SUBSCRIPTIONS, BILLING, PAYMENTS, USAGE }

data class CountBy(val key: String, val count: Long)
data class MoneyBucket(val status: String, val currency: String, val count: Long, val totalMinor: Long)
data class UsageBucket(val appKey: String, val metric: String, val quantity: BigDecimal, val eventCount: Long)

data class PlatformMetrics(
    val period: String,
    val generatedAt: Instant,
    val organizations: List<CountBy>?,
    val subscriptions: List<CountBy>?,
    val invoices: List<MoneyBucket>?,
    val payments: List<MoneyBucket>?,
    val usage: List<UsageBucket>?,
)
