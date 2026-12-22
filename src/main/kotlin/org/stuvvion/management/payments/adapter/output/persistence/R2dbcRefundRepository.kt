package org.stuvvion.management.payments.adapter.output.persistence

import io.r2dbc.spi.Readable
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.dao.DuplicateKeyException
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOne
import org.springframework.r2dbc.core.awaitOneOrNull
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.payments.application.port.output.RefundRepository
import org.stuvvion.management.payments.domain.model.Refund
import org.stuvvion.management.payments.domain.model.RefundStatus
import org.stuvvion.management.shared.domain.exception.ConflictException

class R2dbcRefundRepository(private val db: DatabaseClient) : RefundRepository {

    override suspend fun insertChecked(refund: Refund, paymentAmountMinor: Long): Refund {
        // Serializa los reembolsos del mismo cobro: sin esto, dos solicitudes concurrentes podrían pasar ambas la comprobación.
        db.sql("SELECT 1 FROM payments.payment WHERE id = :id FOR UPDATE").bind("id", refund.paymentId).fetch().awaitOneOrNull()
        if (committedTotal(refund.paymentId) + refund.amountMinor > paymentAmountMinor) throw ConflictException("amount exceeds the refundable balance")
        try {
            var spec = db.sql(INSERT)
                .bind("id", refund.id).bind("pid", refund.paymentId).bind("org", refund.organizationId).bind("amount", refund.amountMinor)
                .bind("cur", refund.currency).bind("reason", refund.reason).bind("status", refund.status.name).bind("key", refund.requestKey)
                .bind("by", refund.requestedBy).bind("cat", refund.createdAt.atOffset(ZoneOffset.UTC))
            spec = refund.approvalId?.let { spec.bind("appr", it) } ?: spec.bindNull("appr", UUID::class.java)
            spec.fetch().awaitRowsUpdated()
        } catch (e: DuplicateKeyException) {
            throw ConflictException("a refund with this requestKey already exists")
        }
        return refund
    }

    override suspend fun findById(id: UUID): Refund? = db.sql("$SELECT WHERE id = :id").bind("id", id).map { row, _ -> row.toRefund() }.awaitOneOrNull()

    override suspend fun findByKey(paymentId: UUID, requestKey: String): Refund? =
        db.sql("$SELECT WHERE payment_id = :pid AND request_key = :key").bind("pid", paymentId).bind("key", requestKey).map { row, _ -> row.toRefund() }.awaitOneOrNull()

    override suspend fun listForPayment(paymentId: UUID): List<Refund> =
        db.sql("$SELECT WHERE payment_id = :pid ORDER BY created_at, id").bind("pid", paymentId).map { row, _ -> row.toRefund() }.flow().toList()

    override suspend fun committedTotal(paymentId: UUID): Long =
        db.sql("SELECT COALESCE(SUM(amount_minor), 0) AS total FROM payments.refund WHERE payment_id = :pid AND status <> 'FAILED'")
            .bind("pid", paymentId).map { row, _ -> row.get("total", Long::class.javaObjectType)!! }.awaitOne()

    override suspend fun refundedTotals(paymentIds: Collection<UUID>): Map<UUID, Long> =
        if (paymentIds.isEmpty()) emptyMap()
        else db.sql("SELECT payment_id, SUM(amount_minor) AS total FROM payments.refund WHERE status = 'SUCCEEDED' AND payment_id IN (:ids) GROUP BY payment_id")
            .bind("ids", paymentIds.toList())
            .map { row, _ -> row.get("payment_id", UUID::class.java)!! to row.get("total", Long::class.javaObjectType)!! }
            .flow().toList().toMap()

    override suspend fun update(refund: Refund, expectedVersion: Long): Refund? {
        var spec = db.sql(UPDATE).bind("id", refund.id).bind("status", refund.status.name).bind("uat", refund.updatedAt.atOffset(ZoneOffset.UTC)).bind("expected", expectedVersion)
        spec = refund.providerRefundId?.let { spec.bind("pr", it) } ?: spec.bindNull("pr", String::class.java)
        spec = refund.failureReason?.let { spec.bind("fr", it) } ?: spec.bindNull("fr", String::class.java)
        return spec.map { row, _ -> row.toRefund() }.awaitOneOrNull()
    }

    override suspend fun listPendingAtProvider(before: Instant, limit: Int): List<Refund> =
        db.sql("$SELECT WHERE status = 'PENDING' AND provider_refund_id IS NOT NULL AND created_at < :before ORDER BY created_at LIMIT :limit")
            .bind("before", before.atOffset(ZoneOffset.UTC)).bind("limit", limit).map { row, _ -> row.toRefund() }.flow().toList()

    private fun Readable.toRefund() = Refund(
        id = get("id", UUID::class.java)!!, paymentId = get("payment_id", UUID::class.java)!!, organizationId = get("organization_id", UUID::class.java)!!,
        amountMinor = get("amount_minor", Long::class.javaObjectType)!!, currency = get("currency", String::class.java)!!, reason = get("reason", String::class.java)!!,
        status = RefundStatus.valueOf(get("status", String::class.java)!!), requestKey = get("request_key", String::class.java)!!,
        providerRefundId = get("provider_refund_id", String::class.java), failureReason = get("failure_reason", String::class.java),
        requestedBy = get("requested_by", String::class.java)!!, approvalId = get("approval_id", UUID::class.java),
        createdAt = get("created_at", OffsetDateTime::class.java)!!.toInstant(), updatedAt = get("updated_at", OffsetDateTime::class.java)!!.toInstant(),
        version = get("version", Long::class.javaObjectType)!!,
    )

    private companion object {
        const val COLUMNS = "id, payment_id, organization_id, amount_minor, currency, reason, status, request_key, provider_refund_id, failure_reason, " +
            "requested_by, approval_id, created_at, updated_at, version"
        const val SELECT = "SELECT $COLUMNS FROM payments.refund"
        const val INSERT = "INSERT INTO payments.refund (id, payment_id, organization_id, amount_minor, currency, reason, status, request_key, requested_by, " +
            "approval_id, created_at, updated_at, version) VALUES (:id, :pid, :org, :amount, :cur, :reason, :status, :key, :by, :appr, :cat, :cat, 0)"
        const val UPDATE = "UPDATE payments.refund SET status = :status, provider_refund_id = :pr, failure_reason = :fr, updated_at = :uat, version = version + 1 " +
            "WHERE id = :id AND version = :expected RETURNING $COLUMNS"
    }
}
