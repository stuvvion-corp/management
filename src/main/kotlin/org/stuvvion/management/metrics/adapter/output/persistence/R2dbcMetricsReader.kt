package org.stuvvion.management.metrics.adapter.output.persistence

import java.util.UUID
import org.stuvvion.management.metrics.domain.model.ClientBilling
import org.stuvvion.management.metrics.domain.model.ClientContact
import org.stuvvion.management.metrics.domain.model.ClientUsage
import org.stuvvion.management.metrics.domain.model.PaymentContext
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

    private companion object {
        /** Columnas del cliente `o` con su propietario más antiguo. */
        const val CLIENT = "o.id AS organization_id, o.name, o.slug, o.status AS org_status, " +
            "(SELECT u.display_name FROM tenantauth.tenant_user u WHERE u.organization_id = o.id AND u.role = 'OWNER' ORDER BY u.created_at LIMIT 1) AS contact_name, " +
            "(SELECT u.email FROM tenantauth.tenant_user u WHERE u.organization_id = o.id AND u.role = 'OWNER' ORDER BY u.created_at LIMIT 1) AS contact_email"
    }

    override suspend fun clientUsage(period: String): List<ClientUsage> =
        db.sql(
            "SELECT u.organization_id, o.name, u.app_key, u.metric, sum(u.quantity) AS q FROM metering.usage_aggregate u " +
                "JOIN organizations.organization o ON o.id = u.organization_id WHERE u.period = :p " +
                "GROUP BY u.organization_id, o.name, u.app_key, u.metric ORDER BY o.name, u.app_key, u.metric",
        ).bind("p", period).map { r, _ ->
            ClientUsage(r.get("organization_id", UUID::class.java)!!, r.get("name", String::class.java)!!, r.get("app_key", String::class.java)!!,
                r.get("metric", String::class.java)!!, r.get("q", BigDecimal::class.java)!!)
        }.flow().toList()

    override suspend fun clientBilling(period: String): List<ClientBilling> =
        db.sql(
            "SELECT $CLIENT, i.id AS invoice_id, i.app_key, i.status AS invoice_status, i.currency, i.total_minor, t.status AS tax_status " +
                "FROM organizations.organization o LEFT JOIN billing.invoice i ON i.organization_id = o.id AND i.period = :p AND i.status <> 'VOID' " +
                "LEFT JOIN billing.tax_document t ON t.invoice_id = i.id ORDER BY o.name, i.app_key LIMIT 2000",
        ).bind("p", period).map { r, _ ->
            ClientBilling(r.client(), r.get("invoice_id", UUID::class.java), r.get("app_key", String::class.java), r.get("invoice_status", String::class.java),
                r.get("currency", String::class.java)?.trim(), r.get("total_minor", java.lang.Long::class.java)?.toLong(), r.get("tax_status", String::class.java))
        }.flow().toList()

    override suspend fun paymentContexts(paymentIds: List<UUID>): List<PaymentContext> =
        db.sql(
            "SELECT $CLIENT, p.id AS payment_id, i.app_key FROM payments.payment p JOIN organizations.organization o ON o.id = p.organization_id " +
                "LEFT JOIN billing.invoice i ON i.id = p.reference_id WHERE p.id IN (:ids)",
        ).bind("ids", paymentIds).map { r, _ -> PaymentContext(r.get("payment_id", UUID::class.java)!!, r.client(), r.get("app_key", String::class.java)) }
            .flow().toList()

    private fun io.r2dbc.spi.Readable.client() = ClientContact(
        get("organization_id", UUID::class.java)!!, get("name", String::class.java)!!, get("slug", String::class.java)!!,
        get("org_status", String::class.java)!!, get("contact_name", String::class.java), get("contact_email", String::class.java),
    )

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
