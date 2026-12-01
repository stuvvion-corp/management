package org.stuvvion.management.support

import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import org.stuvvion.management.usage.application.port.output.UsageStore
import org.stuvvion.management.usage.domain.model.UsageDiscrepancy
import org.stuvvion.management.usage.domain.model.UsageEvent
import org.stuvvion.management.usage.domain.model.UsageKind
import org.stuvvion.management.usage.domain.model.UsageTotal

internal class FakeUsageStore : UsageStore {
    val events = LinkedHashMap<Pair<String, String>, UsageEvent>()
    val aggregate = HashMap<Triple<UUID, String, String>, BigDecimal>() // (org, period, metric) por app fija
    val closed = HashSet<Triple<UUID, String, String>>()
    override suspend fun insertEvent(event: UsageEvent, recordedBy: String, receivedAt: Instant): Boolean =
        events.putIfAbsent(event.appKey to event.eventId, event) == null
    override suspend fun addToAggregate(organizationId: UUID, appKey: String, period: String, metric: String, delta: BigDecimal, now: Instant) {
        aggregate.merge(Triple(organizationId, period, metric), delta) { a, b -> a + b }
    }
    override suspend fun usageEventExists(appKey: String, eventId: String, organizationId: UUID, metric: String) =
        events[appKey to eventId]?.let { it.kind == UsageKind.USAGE && it.organizationId == organizationId && it.metric == metric } ?: false
    override suspend fun isPeriodClosed(organizationId: UUID, appKey: String, period: String) = Triple(organizationId, appKey, period) in closed
    override suspend fun closePeriod(organizationId: UUID, appKey: String, period: String, closedBy: String, at: Instant) { closed += Triple(organizationId, appKey, period) }
    override suspend fun totals(organizationId: UUID, appKey: String, period: String): List<UsageTotal> =
        aggregate.filterKeys { it.first == organizationId && it.second == period }
            .map { (k, v) -> UsageTotal(k.third, "request", v, "api.requests.monthly") }
    override suspend fun reconcile(period: String): List<UsageDiscrepancy> = emptyList()
}
