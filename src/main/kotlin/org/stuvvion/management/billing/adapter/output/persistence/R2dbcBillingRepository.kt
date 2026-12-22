package org.stuvvion.management.billing.adapter.output.persistence

import io.r2dbc.spi.Readable
import java.math.BigDecimal
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOneOrNull
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.billing.application.port.output.InvoiceRepository
import org.stuvvion.management.billing.application.port.output.RateRepository
import org.stuvvion.management.billing.application.result.InvoiceReconciliationPage
import org.stuvvion.management.billing.domain.model.Invoice
import org.stuvvion.management.billing.domain.model.InvoiceDiscrepancy
import org.stuvvion.management.billing.domain.model.InvoiceLine
import org.stuvvion.management.billing.domain.model.InvoiceStatus
import org.stuvvion.management.billing.domain.model.LineKind
import org.stuvvion.management.billing.domain.model.Rate
import org.stuvvion.management.shared.adapter.output.persistence.bindNullable

private data class InvoiceReconciliationRow(
    val invoiceId: UUID,
    val totalMinor: Long,
    val linesSumMinor: Long,
)

class R2dbcBillingRepository(private val db: DatabaseClient) : InvoiceRepository, RateRepository {

    override suspend fun upsert(rate: Rate): Rate =
        db.sql(UPSERT_RATE)
            .bind("id", rate.id).bind("pv", rate.planVersionId).bind("metric", rate.metric).bind("cur", rate.currency)
            .bind("price", rate.priceMinor).bind("per", rate.perUnits).bind("by", rate.createdBy)
            .bind("now", rate.createdAt.atOffset(ZoneOffset.UTC))
            .map { r, _ -> r.toRate() }.awaitOneOrNull()!!

    override suspend fun forPlanVersion(planVersionId: UUID): Map<String, Rate> =
        db.sql(RATES_BY_VERSION).bind("pv", planVersionId).map { r, _ -> r.toRate() }.flow().toList().associateBy { it.metric }

    override suspend fun insertIfAbsent(invoice: Invoice): Boolean {
        val n = db.sql(INSERT_INVOICE)
            .bind("id", invoice.id).bind("org", invoice.organizationId).bind("app", invoice.appKey).bind("period", invoice.period)
            .bind("sub", invoice.subscriptionId).bind("pv", invoice.planVersionId).bind("status", invoice.status.name)
            .bind("cur", invoice.currency).bind("total", invoice.totalMinor).bind("by", invoice.createdBy)
            .bind("now", invoice.createdAt.atOffset(ZoneOffset.UTC))
            .fetch().awaitRowsUpdated()
        if (n == 0L) return false
        for (l in invoice.lines) {
            db.sql(INSERT_LINE)
                .bind("id", l.id).bind("inv", invoice.id).bind("no", l.lineNo).bind("kind", l.kind.name)
                .bindNullable("metric", l.metric, String::class.java).bind("desc", l.description)
                .bind("qty", l.quantity).bind("unit", l.unitPriceMinor).bind("amount", l.amountMinor)
                .fetch().awaitRowsUpdated()
        }
        return true
    }

    override suspend fun find(id: UUID, organizationId: UUID?): Invoice? {
        val header = (if (organizationId == null) db.sql(FIND_BY_ID).bind("id", id)
        else db.sql(FIND_BY_ID_ORG).bind("id", id).bind("org", organizationId))
            .map { r, _ -> r.toInvoice() }.awaitOneOrNull() ?: return null
        return header.copy(lines = linesFor(listOf(id))[id].orEmpty())
    }

    override suspend fun list(organizationId: UUID, includeDraft: Boolean, after: Pair<Instant, UUID>?, limit: Int): List<Invoice> {
        val spec = db.sql(if (after == null) LIST_FIRST else LIST_AFTER)
            .bind("org", organizationId).bind("draft", includeDraft).bind("limit", limit)
        val headers = (if (after == null) spec else
            spec.bind("at", after.first.atOffset(ZoneOffset.UTC)).bind("cid", after.second))
            .map { r, _ -> r.toInvoice() }.flow().toList()
        if (headers.isEmpty()) return headers
        val lines = linesFor(headers.map { it.id })
        return headers.map { it.copy(lines = lines[it.id].orEmpty()) }
    }

    override suspend fun updateStatus(id: UUID, expectedVersion: Long, to: InvoiceStatus, voidReason: String?, now: Instant): Boolean =
        db.sql(UPDATE_STATUS)
            .bind("id", id).bind("v", expectedVersion).bind("status", to.name)
            .bindNullable("reason", voidReason, String::class.java).bind("now", now.atOffset(ZoneOffset.UTC))
            .fetch().awaitRowsUpdated() == 1L

    override suspend fun reconcile(afterId: UUID?, limit: Int): InvoiceReconciliationPage {
        require(limit in 1..1000) { "limit must be between 1 and 1000" }

        val spec = db.sql(if (afterId == null) RECONCILE_FIRST else RECONCILE_AFTER)
        val query = if (afterId == null) spec else spec.bind("after_id", afterId)

        val rows = query.bind("fetch_limit", limit + 1)
            .map { r, _ ->
                InvoiceReconciliationRow(
                    invoiceId = r.get("invoice_id", UUID::class.java)!!,
                    totalMinor = r.get("total_minor", Long::class.javaObjectType)!!,
                    linesSumMinor = r.get("lines_sum", Long::class.javaObjectType)!!,
                )
            }
            .flow()
            .toList()

        val scanned = rows.take(limit)
        val discrepancies = scanned.mapNotNull { row ->
            if (row.totalMinor != row.linesSumMinor) {
                InvoiceDiscrepancy(row.invoiceId, row.totalMinor, row.linesSumMinor)
            } else null
        }

        return InvoiceReconciliationPage(
            items = discrepancies,
            nextAfterId = scanned.lastOrNull()?.invoiceId,
            hasMore = rows.size > limit,
        )
    }

    private suspend fun linesFor(ids: List<UUID>): Map<UUID, List<InvoiceLine>> =
        db.sql(LINES)
            .bind("ids", ids.toTypedArray())
            .map { r, _ ->
                r.get("invoice_id", UUID::class.java)!! to InvoiceLine(
                    r.get("id", UUID::class.java)!!,
                    r.get("line_no", Int::class.javaObjectType)!!,
                    LineKind.valueOf(r.get("kind", String::class.java)!!),
                    r.get("metric", String::class.java),
                    r.get("description", String::class.java)!!,
                    r.get("quantity", BigDecimal::class.java)!!,
                    r.get("unit_price_minor", Long::class.javaObjectType)!!,
                    r.get("amount_minor", Long::class.javaObjectType)!!,
                )
            }
            .flow()
            .toList()
            .groupBy({ it.first }, { it.second })

    private fun Readable.toRate() = Rate(
        get("id", UUID::class.java)!!,
        get("plan_version_id", UUID::class.java)!!,
        get("metric", String::class.java)!!,
        get("currency", String::class.java)!!,
        get("price_minor", Long::class.javaObjectType)!!,
        get("per_units", Long::class.javaObjectType)!!,
        get("created_by", String::class.java)!!,
        get("created_at", OffsetDateTime::class.java)!!.toInstant(),
        get("updated_at", OffsetDateTime::class.java)!!.toInstant(),
    )

    private fun Readable.toInvoice() = Invoice(
        id = get("id", UUID::class.java)!!,
        organizationId = get("organization_id", UUID::class.java)!!,
        appKey = get("app_key", String::class.java)!!,
        period = get("period", String::class.java)!!,
        subscriptionId = get("subscription_id", UUID::class.java)!!,
        planVersionId = get("plan_version_id", UUID::class.java)!!,
        status = InvoiceStatus.valueOf(
            get("status", String::class.java)!!
        ),
        currency = get("currency", String::class.java)!!,
        totalMinor = get("total_minor", Long::class.javaObjectType)!!,
        voidReason = get("void_reason", String::class.java),
        createdBy = get("created_by", String::class.java)!!,
        createdAt = get("created_at", OffsetDateTime::class.java)!!.toInstant(),
        updatedAt = get("updated_at", OffsetDateTime::class.java)!!.toInstant(),
        version = get("version", Long::class.javaObjectType)!!,
        lines = emptyList(),
    )

    private companion object {
        const val RATE_COLS = "id, plan_version_id, metric, currency, price_minor, per_units, created_by, created_at, updated_at"
        const val INV_COLS = "id, organization_id, app_key, period, subscription_id, plan_version_id, status, currency, total_minor, void_reason, created_by, created_at, updated_at, issued_at, paid_at, voided_at, version"

        const val UPSERT_RATE = """
        INSERT INTO billing.rate (id, plan_version_id, metric, currency, price_minor, per_units, created_by, created_at, updated_at)
        VALUES (:id, :pv, :metric, :cur, :price, :per, :by, :now, :now)
        ON CONFLICT (plan_version_id, metric) DO UPDATE
        SET currency = EXCLUDED.currency, price_minor = EXCLUDED.price_minor, per_units = EXCLUDED.per_units, updated_at = EXCLUDED.updated_at
        RETURNING $RATE_COLS
    """

        const val RATES_BY_VERSION = "SELECT $RATE_COLS FROM billing.rate WHERE plan_version_id = :pv ORDER BY metric"

        const val INSERT_INVOICE = """
        INSERT INTO billing.invoice (id, organization_id, app_key, period, subscription_id, plan_version_id, status, currency, total_minor, created_by, created_at, updated_at)
        VALUES (:id, :org, :app, :period, :sub, :pv, :status, :cur, :total, :by, :now, :now)
        ON CONFLICT (organization_id, app_key, period) WHERE status <> 'VOID' DO NOTHING
    """

        const val INSERT_LINE = """
        INSERT INTO billing.invoice_line (id, invoice_id, line_no, kind, metric, description, quantity, unit_price_minor, amount_minor)
        VALUES (:id, :inv, :no, :kind, :metric, :desc, :qty, :unit, :amount)
    """

        const val FIND_BY_ID = "SELECT $INV_COLS FROM billing.invoice WHERE id = :id"
        const val FIND_BY_ID_ORG = "SELECT $INV_COLS FROM billing.invoice WHERE id = :id AND organization_id = :org"

        const val LIST_FIRST = """
        SELECT $INV_COLS FROM billing.invoice
        WHERE organization_id = :org AND (:draft OR status <> 'DRAFT')
        ORDER BY created_at DESC, id DESC LIMIT :limit
    """

        const val LIST_AFTER = """
        SELECT $INV_COLS FROM billing.invoice
        WHERE organization_id = :org AND (:draft OR status <> 'DRAFT')
          AND (created_at, id) < (:at, :cid)
        ORDER BY created_at DESC, id DESC LIMIT :limit
    """

        const val UPDATE_STATUS = """
        UPDATE billing.invoice
        SET status = :status, void_reason = COALESCE(:reason, void_reason), updated_at = :now,
            issued_at = CASE WHEN :status = 'ISSUED' THEN :now ELSE issued_at END,
            paid_at = CASE WHEN :status = 'PAID' THEN :now ELSE paid_at END,
            voided_at = CASE WHEN :status = 'VOID' THEN :now ELSE voided_at END,
            version = version + 1
        WHERE id = :id AND version = :v
    """

        const val LINES = """
        SELECT id, invoice_id, line_no, kind, metric, description, quantity, unit_price_minor, amount_minor
        FROM billing.invoice_line
        WHERE invoice_id = ANY(:ids)
        ORDER BY invoice_id, line_no
    """

        const val RECONCILE_FIRST = """
        WITH invoice_page AS (
            SELECT id, total_minor
            FROM billing.invoice
            ORDER BY id
            LIMIT :fetch_limit
        )
        SELECT p.id AS invoice_id, p.total_minor,
               COALESCE(SUM(l.amount_minor), 0)::bigint AS lines_sum
        FROM invoice_page p
        LEFT JOIN billing.invoice_line l ON l.invoice_id = p.id
        GROUP BY p.id, p.total_minor
        ORDER BY p.id
    """

        const val RECONCILE_AFTER = """
        WITH invoice_page AS (
            SELECT id, total_minor
            FROM billing.invoice
            WHERE id > :after_id
            ORDER BY id
            LIMIT :fetch_limit
        )
        SELECT p.id AS invoice_id, p.total_minor,
               COALESCE(SUM(l.amount_minor), 0)::bigint AS lines_sum
        FROM invoice_page p
        LEFT JOIN billing.invoice_line l ON l.invoice_id = p.id
        GROUP BY p.id, p.total_minor
        ORDER BY p.id
    """
    }
}