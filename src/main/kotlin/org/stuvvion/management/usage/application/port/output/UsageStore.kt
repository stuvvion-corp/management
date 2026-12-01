package org.stuvvion.management.usage.application.port.output

import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import org.stuvvion.management.usage.domain.model.UsageDiscrepancy
import org.stuvvion.management.usage.domain.model.UsageEvent
import org.stuvvion.management.usage.domain.model.UsageTotal

interface UsageStore {

    suspend fun insertEvent(event: UsageEvent, recordedBy: String, receivedAt: Instant): Boolean
    suspend fun addToAggregate(organizationId: UUID, appKey: String, period: String, metric: String, delta: BigDecimal, now: Instant)
    suspend fun usageEventExists(appKey: String, eventId: String, organizationId: UUID, metric: String): Boolean
    suspend fun isPeriodClosed(organizationId: UUID, appKey: String, period: String): Boolean
    suspend fun closePeriod(organizationId: UUID, appKey: String, period: String, closedBy: String, at: Instant)
    suspend fun totals(organizationId: UUID, appKey: String, period: String): List<UsageTotal>
    suspend fun reconcile(period: String): List<UsageDiscrepancy>
}