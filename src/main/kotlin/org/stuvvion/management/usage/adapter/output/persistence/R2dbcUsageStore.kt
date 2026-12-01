package org.stuvvion.management.usage.adapter.output.persistence

import io.r2dbc.spi.Readable
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOne
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.shared.adapter.output.persistence.bindNullable
import org.stuvvion.management.usage.application.port.output.UsageStore
import org.stuvvion.management.usage.domain.model.UsageDiscrepancy
import org.stuvvion.management.usage.domain.model.UsageEvent
import org.stuvvion.management.usage.domain.model.UsageTotal

class R2dbcUsageStore(private val db: DatabaseClient) : UsageStore {

    override suspend fun insertEvent(
        event: UsageEvent,
        recordedBy: String,
        receivedAt: Instant,
    ): Boolean =
        db.sql(INSERT_EVENT)
            .bind("app", event.appKey)
            .bind("eid", event.eventId)
            .bind("org", event.organizationId)
            .bind("metric", event.metric)
            .bind("kind", event.kind.name)
            .bind("qty", event.quantity)
            .bind("unit", event.unit)
            .bind("occurred", event.occurredAt.atOffset(ZoneOffset.UTC))
            .bind("period", event.period)
            .bindNullable("corrects", event.correctsEventId, String::class.java)
            .bindNullable("corr", event.correlationId, String::class.java)
            .bind("schema", event.schemaVersion)
            .bind("received", receivedAt.atOffset(ZoneOffset.UTC))
            .bind("by", recordedBy)
            .fetch()
            .awaitRowsUpdated() == 1L

    override suspend fun addToAggregate(
        organizationId: UUID,
        appKey: String,
        period: String,
        metric: String,
        delta: BigDecimal,
        now: Instant,
    ) {
        db.sql(UPSERT_AGGREGATE)
            .bind("org", organizationId)
            .bind("app", appKey)
            .bind("period", period)
            .bind("metric", metric)
            .bind("qty", delta)
            .bind("now", now.atOffset(ZoneOffset.UTC))
            .fetch()
            .awaitRowsUpdated()
    }

    override suspend fun usageEventExists(
        appKey: String,
        eventId: String,
        organizationId: UUID,
        metric: String,
    ): Boolean =
        db.sql(EVENT_EXISTS)
            .bind("app", appKey)
            .bind("eid", eventId)
            .bind("org", organizationId)
            .bind("metric", metric)
            .map { row, _ -> row.get("found", Boolean::class.javaObjectType) ?: false }
            .awaitOne()

    override suspend fun isPeriodClosed(
        organizationId: UUID,
        appKey: String,
        period: String,
    ): Boolean =
        db.sql(IS_CLOSED)
            .bind("org", organizationId)
            .bind("app", appKey)
            .bind("period", period)
            .map { row, _ -> row.get("found", Boolean::class.javaObjectType) ?: false }
            .awaitOne()

    override suspend fun closePeriod(
        organizationId: UUID,
        appKey: String,
        period: String,
        closedBy: String,
        at: Instant,
    ) {
        db.sql(CLOSE)
            .bind("org", organizationId)
            .bind("app", appKey)
            .bind("period", period)
            .bind("by", closedBy)
            .bind("at", at.atOffset(ZoneOffset.UTC))
            .fetch()
            .awaitRowsUpdated()
    }

    override suspend fun totals(
        organizationId: UUID,
        appKey: String,
        period: String,
    ): List<UsageTotal> =
        db.sql(TOTALS)
            .bind("org", organizationId)
            .bind("app", appKey)
            .bind("period", period)
            .map { row, _ ->
                UsageTotal(
                    metric = row.str("metric"),
                    unit = row.str("unit"),
                    quantity = row.get("quantity", BigDecimal::class.java)!!,
                    entitlementKey = row.get("entitlement_key", String::class.java),
                )
            }
            .flow()
            .toList()

    override suspend fun reconcile(period: String): List<UsageDiscrepancy> =
        db.sql(RECONCILE)
            .bind("period", period)
            .map { row, _ ->
                UsageDiscrepancy(
                    organizationId = row.get("organization_id", UUID::class.java)!!,
                    appKey = row.str("app_key"),
                    metric = row.str("metric"),
                    eventsSum = row.get("events_sum", BigDecimal::class.java)!!,
                    aggregate = row.get("aggregate", BigDecimal::class.java)!!,
                )
            }
            .flow()
            .toList()

    private fun Readable.str(col: String): String =
        get(col, String::class.java)!!

    private companion object {

        const val INSERT_EVENT = """
            INSERT INTO metering.usage_event (
                app_key, event_id, organization_id, metric, kind, quantity,
                unit, occurred_at, period, corrects_event_id, correlation_id,
                schema_version, received_at, recorded_by
            )
            VALUES (
                :app, :eid, :org, :metric, :kind, :qty,
                :unit, :occurred, :period, :corrects, :corr,
                :schema, :received, :by
            )
            ON CONFLICT (app_key, event_id) DO NOTHING
        """

        const val UPSERT_AGGREGATE = """
            INSERT INTO metering.usage_aggregate AS current (
                organization_id, app_key, period, metric,
                quantity, event_count, updated_at
            )
            VALUES (:org, :app, :period, :metric, :qty, 1, :now)
            ON CONFLICT (organization_id, app_key, period, metric) DO UPDATE
            SET quantity = current.quantity + EXCLUDED.quantity,
                event_count = current.event_count + 1,
                updated_at = EXCLUDED.updated_at
        """

        const val EVENT_EXISTS = """
            SELECT EXISTS (
                SELECT 1
                FROM metering.usage_event
                WHERE app_key = :app
                  AND event_id = :eid
                  AND organization_id = :org
                  AND metric = :metric
                  AND kind = 'USAGE'
            ) AS found
        """

        const val IS_CLOSED = """
            SELECT EXISTS (
                SELECT 1
                FROM metering.period_close
                WHERE organization_id = :org
                  AND app_key = :app
                  AND period = :period
            ) AS found
        """

        const val CLOSE = """
            INSERT INTO metering.period_close (
                organization_id, app_key, period, closed_by, closed_at
            )
            VALUES (:org, :app, :period, :by, :at)
            ON CONFLICT (organization_id, app_key, period) DO NOTHING
        """

        const val TOTALS = """
            SELECT a.metric, m.unit, a.quantity, m.entitlement_key
            FROM metering.usage_aggregate a
            INNER JOIN metering.metric m ON m.key = a.metric
            WHERE a.organization_id = :org
              AND a.app_key = :app
              AND a.period = :period
            ORDER BY a.metric
        """

        const val RECONCILE = """
            WITH event_totals AS (
                SELECT organization_id, app_key, metric, SUM(quantity) AS events_sum
                FROM metering.usage_event
                WHERE period = :period
                GROUP BY organization_id, app_key, metric
            ),
            aggregate_totals AS (
                SELECT organization_id, app_key, metric, quantity AS aggregate
                FROM metering.usage_aggregate
                WHERE period = :period
            )
            SELECT COALESCE(e.organization_id, a.organization_id) AS organization_id,
                   COALESCE(e.app_key, a.app_key) AS app_key,
                   COALESCE(e.metric, a.metric) AS metric,
                   COALESCE(e.events_sum, 0) AS events_sum,
                   COALESCE(a.aggregate, 0) AS aggregate
            FROM event_totals e
            FULL OUTER JOIN aggregate_totals a
                ON a.organization_id = e.organization_id
               AND a.app_key = e.app_key
               AND a.metric = e.metric
            WHERE COALESCE(e.events_sum, 0) <> COALESCE(a.aggregate, 0)
            ORDER BY organization_id, app_key, metric
            LIMIT 1000
        """
    }
}