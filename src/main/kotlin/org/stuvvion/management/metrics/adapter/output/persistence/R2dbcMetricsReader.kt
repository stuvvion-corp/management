package org.stuvvion.management.metrics.adapter.output.persistence

import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.toList
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.metrics.application.port.output.MetricsReader
import org.stuvvion.management.metrics.domain.model.CountBy
import org.stuvvion.management.metrics.domain.model.MoneyBucket
import org.stuvvion.management.metrics.domain.model.UsageBucket

/**
 * Reporting adapter: the ONLY place in this context that reads other contexts' tables, and only with aggregate SELECTs.
 * It never writes. (Documented exception to "no cross-context SQL" — see docs/ADR-007-metrics-read-model.md.)
 */
class R2dbcMetricsReader(private val db: DatabaseClient) : MetricsReader {

    override suspend fun organizationsByStatus() = counts("SELECT status AS k, count(*) AS n FROM organizations.organization GROUP BY status ORDER BY status")
    override suspend fun subscriptionsByStatus() = counts("SELECT status AS k, count(*) AS n FROM entitlements.subscription GROUP BY status ORDER BY status")

    private suspend fun counts(sql: String): List<CountBy> =
        db.sql(sql).map { r, _ -> CountBy(r.get("k", String::class.java)!!, r.get("n", java.lang.Long::class.java)!!.toLong()) }.flow().toList()

    override suspend fun invoices(period: String): List<MoneyBucket> =
        db.sql("SELECT status AS s, currency AS c, count(*) AS n, COALESCE(sum(total_minor),0) AS t FROM billing.invoice WHERE period = :p GROUP BY status, currency ORDER BY status, currency")
            .bind("p", period).map { r, _ -> r.bucket() }.flow().toList()

    override suspend fun payments(from: Instant, to: Instant): List<MoneyBucket> =
        db.sql(
            "SELECT status AS s, currency AS c, count(*) AS n, COALESCE(sum(amount_minor),0) AS t FROM payments.payment " +
                "WHERE created_at >= :from AND created_at < :to GROUP BY status, currency ORDER BY status, currency",
        ).bind("from", from.atOffset(ZoneOffset.UTC)).bind("to", to.atOffset(ZoneOffset.UTC)).map { r, _ -> r.bucket() }.flow().toList()

    override suspend fun usage(period: String): List<UsageBucket> =
        db.sql("SELECT app_key, metric, sum(quantity) AS q, sum(event_count) AS n FROM metering.usage_aggregate WHERE period = :p GROUP BY app_key, metric ORDER BY app_key, metric")
            .bind("p", period)
            .map { r, _ -> UsageBucket(r.get("app_key", String::class.java)!!, r.get("metric", String::class.java)!!, r.get("q", BigDecimal::class.java)!!, r.get("n", java.lang.Long::class.java)!!.toLong()) }
            .flow().toList()

    private fun io.r2dbc.spi.Readable.bucket() = MoneyBucket(
        get("s", String::class.java)!!, get("c", String::class.java)!!.trim(), get("n", java.lang.Long::class.java)!!.toLong(), get("t", java.lang.Long::class.java)!!.toLong(),
    )
}
