package org.stuvvion.management.metrics.adapter.input.web.dto

import com.fasterxml.jackson.annotation.JsonInclude
import java.math.BigDecimal
import java.time.Instant
import org.stuvvion.management.metrics.domain.model.PlatformMetrics

data class CountResponse(val key: String, val count: Long)
data class MoneyResponse(val status: String, val currency: String, val count: Long, val totalMinor: Long)
data class UsageResponse(val appKey: String, val metric: String, val quantity: BigDecimal, val eventCount: Long)

/** A section is `null` (omitted) when the caller lacks the scope for it. */
@JsonInclude(JsonInclude.Include.NON_NULL)
data class PlatformMetricsResponse(
    val period: String, val generatedAt: Instant,
    val organizations: List<CountResponse>?, val subscriptions: List<CountResponse>?,
    val invoices: List<MoneyResponse>?, val payments: List<MoneyResponse>?, val usage: List<UsageResponse>?,
)

fun PlatformMetrics.toResponse() = PlatformMetricsResponse(
    period, generatedAt,
    organizations?.map { CountResponse(it.key, it.count) }, subscriptions?.map { CountResponse(it.key, it.count) },
    invoices?.map { MoneyResponse(it.status, it.currency, it.count, it.totalMinor) },
    payments?.map { MoneyResponse(it.status, it.currency, it.count, it.totalMinor) },
    usage?.map { UsageResponse(it.appKey, it.metric, it.quantity, it.eventCount) },
)
