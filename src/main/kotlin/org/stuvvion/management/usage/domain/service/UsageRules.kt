package org.stuvvion.management.usage.domain.service

import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.usage.domain.model.MetricDefinition
import org.stuvvion.management.usage.domain.model.RejectionCode
import org.stuvvion.management.usage.domain.model.UsageEvent
import org.stuvvion.management.usage.domain.model.UsageKind

object UsageRules {
    const val SUPPORTED_SCHEMA = 1
    const val MAX_BATCH = 500
    private val EVENT_ID = Regex("^[A-Za-z0-9._:-]{1,100}$")
    private val CORRELATION = Regex("^[A-Za-z0-9._-]{1,64}$")
    private val MAX = BigDecimal("1000000000000")
    private const val MAX_SCALE = 6

    fun periodOf(instant: Instant): String {
        val d = instant.atZone(ZoneOffset.UTC)
        return "%04d-%02d".format(d.year, d.monthValue)
    }

    fun parsePeriod(raw: String): String {
        if (!Regex("^[0-9]{4}-(0[1-9]|1[0-2])$").matches(raw)) throw InvalidInputException("period must be YYYY-MM")
        return raw
    }

    fun check(
        e: UsageEvent,
        metric: MetricDefinition?,
        now: Instant,
        lateWindow: Duration,
        skew: Duration,
    ): RejectionCode? {
        if (!EVENT_ID.matches(e.eventId) || e.correlationId?.let { CORRELATION.matches(it) } == false) return RejectionCode.INVALID_EVENT
        if (e.schemaVersion != SUPPORTED_SCHEMA) return RejectionCode.UNSUPPORTED_SCHEMA
        if (metric == null) return RejectionCode.UNKNOWN_METRIC
        if (e.unit != metric.unit) return RejectionCode.UNIT_MISMATCH
        val q = e.quantity
        val validQuantity = q.scale() <= MAX_SCALE && q.abs() < MAX && when (e.kind) {
            UsageKind.USAGE -> q.signum() > 0 && e.correctsEventId == null
            UsageKind.CORRECTION -> q.signum() != 0 && e.correctsEventId != null
        }
        if (!validQuantity) return RejectionCode.INVALID_QUANTITY
        if (e.occurredAt.isBefore(now.minus(lateWindow)) || e.occurredAt.isAfter(now.plus(skew))) return RejectionCode.OUT_OF_WINDOW
        return null
    }

    fun overage(quantity: BigDecimal, included: Long?): BigDecimal =
        (quantity - BigDecimal(included ?: 0L)).max(BigDecimal.ZERO)
}