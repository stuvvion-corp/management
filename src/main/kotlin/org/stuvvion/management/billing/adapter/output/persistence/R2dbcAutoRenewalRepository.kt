package org.stuvvion.management.billing.adapter.output.persistence

import io.r2dbc.spi.Readable
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOneOrNull
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.billing.application.port.output.AutoRenewalRepository
import org.stuvvion.management.billing.domain.model.AutoRenewal
import org.stuvvion.management.billing.domain.model.AutoRenewalStatus
import org.stuvvion.management.billing.domain.model.RenewalCard
import org.stuvvion.management.billing.domain.model.RenewalConsent
import org.stuvvion.management.shared.adapter.output.persistence.bindNullable

class R2dbcAutoRenewalRepository(private val db: DatabaseClient) : AutoRenewalRepository {
    override suspend fun find(subscriptionId: UUID): AutoRenewal? =
        db.sql("$SELECT WHERE subscription_id = :sub").bind("sub", subscriptionId).map { r, _ -> r.toRenewal() }.awaitOneOrNull()

    override suspend fun save(renewal: AutoRenewal): Boolean = db.sql(UPSERT)
        .bind("id", renewal.id).bind("org", renewal.organizationId).bind("app", renewal.appKey).bind("sub", renewal.subscriptionId)
        .bind("status", renewal.status.name).bind("invoice", renewal.invoiceId)
        .bind("amount", renewal.consent.amountMinor).bind("currency", renewal.consent.currency).bind("period", renewal.consent.period)
        .bind("terms", renewal.consent.termsVersion).bind("aat", renewal.consent.acceptedAt.utc()).bind("aby", renewal.consent.acceptedBy)
        .bindNullable("aip", renewal.consent.ip, String::class.java).bind("email", renewal.payerEmail)
        .bindNullable("cipher", renewal.card.tokenCipher, String::class.java).bindNullable("key", renewal.card.tokenKeyId, String::class.java)
        .bindNullable("brand", renewal.card.brand, String::class.java).bindNullable("last4", renewal.card.last4, String::class.java)
        .bindNullable("expiry", renewal.card.expiry, String::class.java)
        .bindNullable("due", renewal.dueAt?.utc(), OffsetDateTime::class.java).bindNullable("next", renewal.nextAttemptAt?.utc(), OffsetDateTime::class.java)
        .bind("attempts", renewal.attempts).bindNullable("notice", renewal.noticeSentFor?.utc(), OffsetDateTime::class.java)
        .bindNullable("reason", renewal.reason, String::class.java)
        .bind("cat", renewal.createdAt.utc()).bind("uat", renewal.updatedAt.utc()).bind("version", renewal.version)
        .fetch().awaitRowsUpdated() > 0

    override suspend fun listDue(now: Instant, limit: Int): List<AutoRenewal> =
        db.sql("$SELECT WHERE status = 'ACTIVE' AND next_attempt_at <= :now ORDER BY next_attempt_at LIMIT :limit")
            .bind("now", now.utc()).bind("limit", limit).map { r, _ -> r.toRenewal() }.flow().toList()

    override suspend fun listToNotify(from: Instant, until: Instant, limit: Int): List<AutoRenewal> =
        db.sql("$SELECT WHERE status = 'ACTIVE' AND due_at > :from AND due_at <= :until AND notice_sent_for IS DISTINCT FROM due_at ORDER BY due_at LIMIT :limit")
            .bind("from", from.utc()).bind("until", until.utc()).bind("limit", limit).map { r, _ -> r.toRenewal() }.flow().toList()

    private fun Instant.utc() = atOffset(ZoneOffset.UTC)
    private fun Readable.str(name: String): String? = get(name, String::class.java)
    private fun Readable.at(name: String): Instant? = get(name, OffsetDateTime::class.java)?.toInstant()

    private fun Readable.toRenewal() = AutoRenewal(
        id = get("id", UUID::class.java)!!, organizationId = get("organization_id", UUID::class.java)!!, appKey = str("app_key")!!,
        subscriptionId = get("subscription_id", UUID::class.java)!!, status = AutoRenewalStatus.valueOf(str("status")!!),
        invoiceId = get("invoice_id", UUID::class.java)!!,
        consent = RenewalConsent(get("amount_minor", Long::class.javaObjectType)!!, str("currency")!!, str("period")!!, str("terms_version")!!,
            at("accepted_at")!!, str("accepted_by")!!, str("accepted_ip")),
        payerEmail = str("payer_email")!!,
        card = RenewalCard(str("card_token_cipher"), str("card_token_key_id"), str("card_brand"), str("card_last4"), str("card_expiry")),
        dueAt = at("due_at"), nextAttemptAt = at("next_attempt_at"), attempts = get("attempts", Int::class.javaObjectType)!!,
        noticeSentFor = at("notice_sent_for"), reason = str("reason"), createdAt = at("created_at")!!, updatedAt = at("updated_at")!!,
        version = get("version", Long::class.javaObjectType)!!,
    )

    private companion object {
        const val COLUMNS = "id, organization_id, app_key, subscription_id, status, invoice_id, amount_minor, currency, period, terms_version, accepted_at, accepted_by, " +
            "accepted_ip, payer_email, card_token_cipher, card_token_key_id, card_brand, card_last4, card_expiry, due_at, next_attempt_at, attempts, " +
            "notice_sent_for, reason, created_at, updated_at, version"
        const val SELECT = "SELECT $COLUMNS FROM billing.auto_renewal"
        const val UPSERT = """
        INSERT INTO billing.auto_renewal ($COLUMNS)
        VALUES (:id, :org, :app, :sub, :status, :invoice, :amount, :currency, :period, :terms, :aat, :aby, :aip, :email, :cipher, :key, :brand, :last4, :expiry,
                :due, :next, :attempts, :notice, :reason, :cat, :uat, 0)
        ON CONFLICT (subscription_id) DO UPDATE
        SET status = EXCLUDED.status, invoice_id = EXCLUDED.invoice_id, amount_minor = EXCLUDED.amount_minor, currency = EXCLUDED.currency,
            period = EXCLUDED.period, terms_version = EXCLUDED.terms_version, accepted_at = EXCLUDED.accepted_at, accepted_by = EXCLUDED.accepted_by,
            accepted_ip = EXCLUDED.accepted_ip, payer_email = EXCLUDED.payer_email, card_token_cipher = EXCLUDED.card_token_cipher,
            card_token_key_id = EXCLUDED.card_token_key_id, card_brand = EXCLUDED.card_brand, card_last4 = EXCLUDED.card_last4,
            card_expiry = EXCLUDED.card_expiry, due_at = EXCLUDED.due_at, next_attempt_at = EXCLUDED.next_attempt_at, attempts = EXCLUDED.attempts,
            notice_sent_for = EXCLUDED.notice_sent_for, reason = EXCLUDED.reason, updated_at = EXCLUDED.updated_at, version = auto_renewal.version + 1
        WHERE auto_renewal.version = :version
    """
    }
}
