package org.stuvvion.management.observability.adapter.output.persistence

import io.r2dbc.spi.Readable
import java.time.Instant
import java.time.ZoneOffset
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOne
import org.stuvvion.management.observability.application.port.output.BusinessHealthReader
import org.stuvvion.management.observability.domain.model.Attention
import org.stuvvion.management.observability.domain.model.PaymentTotals
import org.stuvvion.management.observability.domain.model.TaxDocumentTotals

/** Segundo adaptador de lectura agregada sobre tablas de otros contextos (ADR-007): solo recuentos, nunca filas ni escrituras. */
class R2dbcBusinessHealthReader(private val db: DatabaseClient) : BusinessHealthReader {

    override suspend fun payments(from: Instant, to: Instant): PaymentTotals =
        db.sql(
            "SELECT count(*) FILTER (WHERE status = 'SUCCEEDED') AS succeeded, count(*) FILTER (WHERE status IN ('EXPIRED','CANCELLED')) AS not_completed, " +
                "count(*) FILTER (WHERE status = 'PENDING') AS pending FROM payments.payment WHERE created_at >= :from AND created_at < :to",
        ).bind("from", from.atOffset(ZoneOffset.UTC)).bind("to", to.atOffset(ZoneOffset.UTC))
            .map { r, _ -> PaymentTotals(r.count("succeeded"), r.count("not_completed"), r.count("pending")) }.awaitOne()

    override suspend fun taxDocuments(from: Instant, to: Instant): TaxDocumentTotals =
        db.sql(
            "SELECT count(*) FILTER (WHERE status = 'AUTHORIZED') AS authorized, count(*) FILTER (WHERE status = 'REJECTED') AS rejected, " +
                "count(*) FILTER (WHERE status IN ('PENDING','SENT')) AS pending, " +
                "CAST(percentile_cont(0.5) WITHIN GROUP (ORDER BY extract(epoch FROM authorized_at - created_at)) FILTER (WHERE authorized_at IS NOT NULL) AS bigint) AS p50 " +
                "FROM billing.tax_document WHERE created_at >= :from AND created_at < :to",
        ).bind("from", from.atOffset(ZoneOffset.UTC)).bind("to", to.atOffset(ZoneOffset.UTC))
            .map { r, _ -> TaxDocumentTotals(r.count("authorized"), r.count("rejected"), r.count("pending"), r.get("p50", Long::class.javaObjectType)) }.awaitOne()

    override suspend fun attention(lateSince: Instant): Attention =
        db.sql(
            "SELECT (SELECT count(*) FROM billing.tax_document WHERE status = 'REJECTED') AS tax_rejected, " +
                "(SELECT count(*) FROM billing.tax_document WHERE status IN ('PENDING','SENT') AND created_at < :late) AS tax_delayed, " +
                "(SELECT count(*) FROM billing.tax_document WHERE status = 'VOID_REQUIRED') AS tax_void, " +
                "(SELECT count(*) FROM payments.payment WHERE notified_at IS NULL AND status <> 'PENDING' AND settled_at < :late) AS not_applied, " +
                "(SELECT count(*) FROM payments.payment WHERE receipt_sent_at IS NULL AND status = 'SUCCEEDED' AND payer_email IS NOT NULL AND settled_at < :late) AS receipts, " +
                "(SELECT count(*) FROM payments.refund WHERE status = 'MANUAL_REQUIRED') AS refunds, " +
                "(SELECT count(*) FROM incidents.incident WHERE status NOT IN ('RESOLVED','CLOSED')) AS incidents",
        ).bind("late", lateSince.atOffset(ZoneOffset.UTC)).map { r, _ ->
            Attention(r.count("tax_rejected"), r.count("tax_delayed"), r.count("tax_void"), r.count("not_applied"), r.count("receipts"), r.count("refunds"), r.count("incidents"))
        }.awaitOne()

    private fun Readable.count(name: String): Long = get(name, Long::class.javaObjectType) ?: 0
}
