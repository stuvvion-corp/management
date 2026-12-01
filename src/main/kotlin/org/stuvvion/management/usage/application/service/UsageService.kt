package org.stuvvion.management.usage.application.service

import java.time.Clock
import java.time.Duration
import java.util.UUID
import org.stuvvion.management.catalog.api.ApplicationLookup
import org.stuvvion.management.organizations.api.OrganizationLookup
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.usage.api.UsageApi
import org.stuvvion.management.usage.application.command.UsageEventCommand
import org.stuvvion.management.usage.application.port.input.GetUsageSummary
import org.stuvvion.management.usage.application.port.input.IngestUsage
import org.stuvvion.management.usage.application.port.input.ReconcileUsage
import org.stuvvion.management.usage.application.port.output.IncludedQuantities
import org.stuvvion.management.usage.application.port.output.MetricCatalog
import org.stuvvion.management.usage.application.port.output.UsageStore
import org.stuvvion.management.usage.application.result.IngestResult
import org.stuvvion.management.usage.application.result.RejectedEvent
import org.stuvvion.management.usage.domain.model.MetricUsage
import org.stuvvion.management.usage.domain.model.RejectionCode
import org.stuvvion.management.usage.domain.model.UsageCaller
import org.stuvvion.management.usage.domain.model.UsageDiscrepancy
import org.stuvvion.management.usage.domain.model.UsageEvent
import org.stuvvion.management.usage.domain.model.UsageKind
import org.stuvvion.management.usage.domain.model.UsageSummary
import org.stuvvion.management.usage.domain.model.UsageTotal
import org.stuvvion.management.usage.domain.service.UsageRules

class UsageService(
    private val store: UsageStore,
    private val metrics: MetricCatalog,
    private val included: IncludedQuantities,
    private val organizations: OrganizationLookup,
    private val applications: ApplicationLookup,
    private val tx: TransactionRunner,
    private val clock: Clock,
    private val lateWindow: Duration = Duration.ofDays(7),
    private val skew: Duration = Duration.ofMinutes(5),
) : IngestUsage, GetUsageSummary, ReconcileUsage, UsageApi {

    override suspend fun ingest(callerAppKey: String, events: List<UsageEventCommand>, actor: Actor): IngestResult {
        if (events.isEmpty() || events.size > UsageRules.MAX_BATCH) throw InvalidInputException("batch must contain 1..${UsageRules.MAX_BATCH} events")
        val now = clock.instant()
        val catalog = metrics.all()
        val appActive = applications.isActive(callerAppKey)
        val orgExists = events.map { it.organizationId }.distinct().associateWith { organizations.exists(it) }

        val rejected = mutableListOf<RejectedEvent>()
        val valid = mutableListOf<Pair<Int, UsageEvent>>()
        events.forEachIndexed { index, c ->
            val scopeOk = appActive && c.appKey == callerAppKey && orgExists[c.organizationId] == true
            if (!scopeOk) { rejected += RejectedEvent(index, c.eventId, RejectionCode.UNKNOWN_SCOPE); return@forEachIndexed }
            val event = UsageEvent(
                c.eventId, c.organizationId, c.appKey, c.metric, c.kind, c.quantity, c.unit, c.occurredAt,
                UsageRules.periodOf(c.occurredAt), c.correctsEventId, c.correlationId, c.schemaVersion,
            )
            val code = UsageRules.check(event, catalog[c.metric], now, lateWindow, skew)
            if (code != null) rejected += RejectedEvent(index, c.eventId, code) else valid += index to event
        }

        var accepted = 0
        var duplicates = 0
        val ordered = valid.sortedWith(compareBy({ it.second.organizationId }, { it.second.period }, { it.second.metric }, { it.second.eventId }))
        tx.inTransaction {
            val closed = HashMap<Triple<UUID, String, String>, Boolean>()
            for ((index, e) in ordered) {
                val isClosed = closed.getOrPut(Triple(e.organizationId, e.appKey, e.period)) { store.isPeriodClosed(e.organizationId, e.appKey, e.period) }
                if (isClosed) { rejected += RejectedEvent(index, e.eventId, RejectionCode.PERIOD_CLOSED); continue }
                if (e.kind == UsageKind.CORRECTION && !store.usageEventExists(e.appKey, e.correctsEventId!!, e.organizationId, e.metric)) {
                    rejected += RejectedEvent(index, e.eventId, RejectionCode.UNKNOWN_CORRECTION_TARGET); continue
                }
                if (store.insertEvent(e, actor.id, now)) {
                    store.addToAggregate(e.organizationId, e.appKey, e.period, e.metric, e.quantity, now)
                    accepted++
                } else {
                    duplicates++
                }
            }
        }
        return IngestResult(accepted, duplicates, rejected.sortedBy { it.index })
    }

    override suspend fun summary(caller: UsageCaller, organizationId: UUID, appKey: String, period: String): UsageSummary {
        UsageRules.parsePeriod(period)

        val allowed = when (caller) {
            UsageCaller.Platform -> true
            is UsageCaller.Tenant -> caller.organizationId == organizationId
            is UsageCaller.Service -> caller.appKey == appKey
        }
        if (!allowed || !organizations.exists(organizationId)) throw NotFoundException("usage")
        val grants = included.includedFor(organizationId, appKey)
        val rows = store.totals(organizationId, appKey, period).map { t ->
            val inc = t.entitlementKey?.let { grants[it] }
            MetricUsage(t.metric, t.unit, t.quantity, inc, UsageRules.overage(t.quantity, inc))
        }
        return UsageSummary(organizationId, appKey, period, rows)
    }

    override suspend fun reconcile(period: String): List<UsageDiscrepancy> = store.reconcile(UsageRules.parsePeriod(period))

    override suspend fun totals(organizationId: UUID, appKey: String, period: String): List<UsageTotal> =
        store.totals(organizationId, appKey, UsageRules.parsePeriod(period))

    override suspend fun closePeriod(organizationId: UUID, appKey: String, period: String, closedBy: String) =
        store.closePeriod(organizationId, appKey, UsageRules.parsePeriod(period), closedBy, clock.instant())
}