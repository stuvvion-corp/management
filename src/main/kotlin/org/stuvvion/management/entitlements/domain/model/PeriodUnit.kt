package org.stuvvion.management.entitlements.domain.model

import java.time.Instant
import java.time.ZoneOffset
import org.stuvvion.management.shared.domain.exception.InvalidInputException

enum class PeriodUnit {
    MONTH,
    YEAR;

    fun after(start: Instant): Instant {
        val utc = start.atZone(ZoneOffset.UTC)
        return (if (this == MONTH) utc.plusMonths(1) else utc.plusYears(1)).toInstant()
    }

    companion object {
        fun fromName(raw: String?): PeriodUnit? =
            raw?.let { r -> entries.firstOrNull { it.name == r } ?: throw InvalidInputException("unsupported billing period") }
    }
}