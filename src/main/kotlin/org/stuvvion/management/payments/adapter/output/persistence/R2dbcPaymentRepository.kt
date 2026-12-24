package org.stuvvion.management.payments.adapter.output.persistence

import kotlinx.coroutines.reactor.awaitSingle
import io.r2dbc.spi.Readable
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.dao.DuplicateKeyException
import org.stuvvion.management.payments.application.query.ListPaymentsQuery
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOneOrNull
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.payments.api.model.PaymentPurpose
import org.stuvvion.management.payments.api.model.ThreeDsStep
import org.stuvvion.management.payments.application.port.output.PaymentRepository
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.PaymentStatus
import org.stuvvion.management.shared.domain.exception.ConflictException

class R2dbcPaymentRepository(private val db: DatabaseClient) : PaymentRepository {

    override suspend fun insert(payment: Payment): Payment {
        try {
            db.sql(INSERT)
                .bind("id", payment.id).bind("provider", payment.provider.name).bind("purpose", payment.purpose.name)
                .bind("ref", payment.referenceId).bind("org", payment.organizationId).bind("amount", payment.amountMinor)
                .bind("cur", payment.currency).bind("descr", payment.description).bind("status", payment.status.name)
                .bind("cat", payment.createdAt.atOffset(ZoneOffset.UTC))
                .let { s -> payment.payerEmail?.let { s.bind("pem", it) } ?: s.bindNull("pem", String::class.java) }
                .fetch().awaitRowsUpdated()
        } catch (e: DuplicateKeyException) {
            throw ConflictException("a checkout is already open for this item")
        }
        return payment
    }

    override suspend fun findById(id: UUID): Payment? = db.sql("$SELECT WHERE id = :id").bind("id", id).map { row, _ -> row.toPayment() }.awaitOneOrNull()

    override suspend fun hasRefundable(purpose: PaymentPurpose, referenceId: UUID, since: Instant): Boolean =
        db.sql(
            """
            SELECT EXISTS (
                SELECT 1 FROM payments.payment p
                WHERE p.purpose = :p AND p.reference_id = :r AND p.status = 'SUCCEEDED'
                  AND (
                    EXISTS (SELECT 1 FROM payments.refund f WHERE f.payment_id = p.id AND f.status IN ('PENDING', 'MANUAL_REQUIRED'))
                    OR ((p.settled_at IS NULL OR p.settled_at >= :since)
                        AND (SELECT COALESCE(SUM(f.amount_minor), 0) FROM payments.refund f WHERE f.payment_id = p.id AND f.status = 'SUCCEEDED') < p.amount_minor)
                  )
            ) AS found
            """,
        )
            .bind("p", purpose.name).bind("r", referenceId).bind("since", since)
            .map { row, _ -> row.get("found", java.lang.Boolean::class.java)!!.booleanValue() }.one().awaitSingle()

    override suspend fun findOpen(purpose: PaymentPurpose, referenceId: UUID): Payment? =
        db.sql("$SELECT WHERE purpose = :purpose AND reference_id = :ref AND status = 'PENDING'")
            .bind("purpose", purpose.name).bind("ref", referenceId).map { row, _ -> row.toPayment() }.awaitOneOrNull()

    override suspend fun update(payment: Payment, expectedVersion: Long): Payment? {
        var spec = db.sql(UPDATE)
            .bind("id", payment.id).bind("status", payment.status.name).bind("uat", payment.updatedAt.atOffset(ZoneOffset.UTC)).bind("expected", expectedVersion)
        spec = payment.providerSessionId?.let { spec.bind("sid", it) } ?: spec.bindNull("sid", String::class.java)
        spec = payment.providerReference?.let { spec.bind("pref", it) } ?: spec.bindNull("pref", String::class.java)
        spec = payment.checkoutUrl?.let { spec.bind("url", it) } ?: spec.bindNull("url", String::class.java)
        spec = payment.authorizationCode?.let { spec.bind("acode", it) } ?: spec.bindNull("acode", String::class.java)
        spec = payment.settledAt?.let { spec.bind("sat", it.atOffset(ZoneOffset.UTC)) } ?: spec.bindNull("sat", OffsetDateTime::class.java)
        spec = payment.payerEmail?.let { spec.bind("pem", it) } ?: spec.bindNull("pem", String::class.java)
        spec = payment.cardAttemptAt?.let { spec.bind("caat", it.atOffset(ZoneOffset.UTC)) } ?: spec.bindNull("caat", OffsetDateTime::class.java)
        spec = payment.cardAttemptReference?.let { spec.bind("caref", it) } ?: spec.bindNull("caref", String::class.java)
        spec = payment.cardAuthentication?.let { spec.bind("cauth", it.name) } ?: spec.bindNull("cauth", String::class.java)
        return spec.map { row, _ -> row.toPayment() }.awaitOneOrNull()
    }

    override suspend fun markNotified(id: UUID, now: Instant): Boolean =
        db.sql("UPDATE payments.payment SET notified_at = :now WHERE id = :id AND notified_at IS NULL")
            .bind("now", now.atOffset(ZoneOffset.UTC)).bind("id", id).fetch().awaitRowsUpdated() > 0

    override suspend fun markReceiptSent(id: UUID, now: Instant): Boolean =
        db.sql("UPDATE payments.payment SET receipt_sent_at = :now WHERE id = :id AND receipt_sent_at IS NULL")
            .bind("now", now.atOffset(ZoneOffset.UTC)).bind("id", id).fetch().awaitRowsUpdated() > 0

    override suspend fun listReceiptPending(settledBefore: Instant, limit: Int): List<Payment> =
        db.sql("$SELECT WHERE receipt_sent_at IS NULL AND status = 'SUCCEEDED' AND payer_email IS NOT NULL AND settled_at < :before ORDER BY settled_at LIMIT :limit")
            .bind("before", settledBefore.atOffset(ZoneOffset.UTC)).bind("limit", limit).map { row, _ -> row.toPayment() }.flow().toList()

    override suspend fun listUnnotified(finalBefore: Instant, limit: Int): List<Payment> =
        db.sql("$SELECT WHERE notified_at IS NULL AND status <> 'PENDING' AND settled_at < :before ORDER BY settled_at LIMIT :limit")
            .bind("before", finalBefore.atOffset(ZoneOffset.UTC)).bind("limit", limit).map { row, _ -> row.toPayment() }.flow().toList()

    override suspend fun listStalePending(createdBefore: Instant, limit: Int): List<Payment> =
        db.sql("$SELECT WHERE status = 'PENDING' AND created_at < :before ORDER BY created_at LIMIT :limit")
            .bind("before", createdBefore.atOffset(ZoneOffset.UTC)).bind("limit", limit).map { row, _ -> row.toPayment() }.flow().toList()

    override suspend fun list(query: ListPaymentsQuery): List<Payment> {
        val where = mutableListOf("TRUE")
        query.organizationId?.let { where += "organization_id = :org" }
        query.status?.let { where += "status = :status" }
        query.provider?.let { where += "provider = :provider" }
        query.createdBefore?.let { where += "created_at < :before" }
        query.cursor?.let { where += "(created_at, id) < (:cat, :cid)" }
        var spec = db.sql("$SELECT WHERE " + where.joinToString(" AND ") + " ORDER BY created_at DESC, id DESC LIMIT :limit")
        query.organizationId?.let { spec = spec.bind("org", it) }
        query.status?.let { spec = spec.bind("status", it.name) }
        query.provider?.let { spec = spec.bind("provider", it.name) }
        query.createdBefore?.let { spec = spec.bind("before", it.atOffset(ZoneOffset.UTC)) }
        query.cursor?.let { spec = spec.bind("cat", it.createdAt.atOffset(ZoneOffset.UTC)).bind("cid", it.id) }
        return spec.bind("limit", query.limit).map { row, _ -> row.toPayment() }.flow().toList()
    }

    private fun Readable.toPayment() = Payment(
        id = get("id", UUID::class.java)!!,
        provider = PaymentProvider.valueOf(get("provider", String::class.java)!!),
        purpose = PaymentPurpose.valueOf(get("purpose", String::class.java)!!),
        referenceId = get("reference_id", UUID::class.java)!!,
        organizationId = get("organization_id", UUID::class.java)!!,
        amountMinor = get("amount_minor", Long::class.javaObjectType)!!,
        currency = get("currency", String::class.java)!!,
        description = get("description", String::class.java)!!,
        status = PaymentStatus.valueOf(get("status", String::class.java)!!),
        providerSessionId = get("provider_session_id", String::class.java),
        providerReference = get("provider_reference", String::class.java),
        checkoutUrl = get("checkout_url", String::class.java),
        createdAt = get("created_at", OffsetDateTime::class.java)!!.toInstant(),
        updatedAt = get("updated_at", OffsetDateTime::class.java)!!.toInstant(),
        settledAt = get("settled_at", OffsetDateTime::class.java)?.toInstant(),
        notifiedAt = get("notified_at", OffsetDateTime::class.java)?.toInstant(),
        version = get("version", Long::class.javaObjectType)!!,
        payerEmail = get("payer_email", String::class.java),
        authorizationCode = get("authorization_code", String::class.java),
        receiptSentAt = get("receipt_sent_at", OffsetDateTime::class.java)?.toInstant(),
        cardAttemptAt = get("card_attempt_at", OffsetDateTime::class.java)?.toInstant(),
        cardAttemptReference = get("card_attempt_reference", String::class.java),
        cardAuthentication = get("card_authentication", String::class.java)?.let(ThreeDsStep::valueOf),
    )

    private companion object {
        const val COLUMNS = "id, provider, purpose, reference_id, organization_id, amount_minor, currency, description, status, provider_session_id, " +
            "provider_reference, checkout_url, created_at, updated_at, settled_at, notified_at, version, payer_email, authorization_code, receipt_sent_at, " +
            "card_attempt_at, card_attempt_reference, card_authentication"
        const val SELECT = "SELECT $COLUMNS FROM payments.payment"
        const val INSERT = "INSERT INTO payments.payment (id, provider, purpose, reference_id, organization_id, amount_minor, currency, description, status, " +
            "created_at, updated_at, version, payer_email) VALUES (:id, :provider, :purpose, :ref, :org, :amount, :cur, :descr, :status, :cat, :cat, 0, :pem)"
        const val UPDATE = "UPDATE payments.payment SET status = :status, provider_session_id = :sid, provider_reference = :pref, checkout_url = :url, " +
            "payer_email = COALESCE(payer_email, :pem), authorization_code = COALESCE(:acode, authorization_code), settled_at = :sat, " +
            "card_attempt_at = :caat, card_attempt_reference = :caref, card_authentication = :cauth, updated_at = :uat, version = version + 1 WHERE id = :id AND version = :expected RETURNING $COLUMNS"
    }
}
