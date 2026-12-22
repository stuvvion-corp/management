package org.stuvvion.management.billing.adapter.output.persistence

import io.r2dbc.spi.Readable
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOneOrNull
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.billing.application.port.output.TaxDocumentRepository
import org.stuvvion.management.billing.domain.model.TaxBuyer
import org.stuvvion.management.billing.domain.model.TaxDocument
import org.stuvvion.management.billing.domain.model.TaxDocumentStatus
import org.stuvvion.management.billing.domain.model.TaxIdType
import org.stuvvion.management.shared.adapter.output.persistence.bindNullable

class R2dbcTaxDocumentRepository(private val db: DatabaseClient) : TaxDocumentRepository {

    override suspend fun insertIfAbsent(document: TaxDocument): Boolean = db.sql(INSERT)
        .bind("id", document.invoiceId).bind("org", document.organizationId).bind("status", document.status.name)
        .bind("method", document.paymentMethod).bind("no", document.requestNo)
        .bind("next", document.nextAttemptAt.atOffset(ZoneOffset.UTC)).bind("now", document.createdAt.atOffset(ZoneOffset.UTC))
        .fetch().awaitRowsUpdated() == 1L

    override suspend fun find(invoiceId: UUID): TaxDocument? =
        db.sql(FIND).bind("id", invoiceId).map { r, _ -> r.toDocument() }.awaitOneOrNull()

    override suspend fun listByOrganization(organizationId: UUID, limit: Int): List<TaxDocument> =
        db.sql(LIST_BY_ORG).bind("org", organizationId).bind("limit", limit).map { r, _ -> r.toDocument() }.flow().toList()

    override suspend fun listByStatus(status: TaxDocumentStatus?, limit: Int): List<TaxDocument> =
        db.sql(LIST_BY_STATUS).bindNullable("status", status?.name, String::class.java).bind("limit", limit).map { r, _ -> r.toDocument() }.flow().toList()

    override suspend fun listDue(now: Instant, limit: Int): List<TaxDocument> =
        db.sql(LIST_DUE).bind("now", now.atOffset(ZoneOffset.UTC)).bind("limit", limit).map { r, _ -> r.toDocument() }.flow().toList()

    override suspend fun update(document: TaxDocument): TaxDocument? {
        val b = document.buyer
        val updated = db.sql(UPDATE)
            .bind("id", document.invoiceId).bind("v", document.version).bind("status", document.status.name).bind("no", document.requestNo)
            .bindNullable("date", document.issueDate, LocalDate::class.java)
            .bindNullable("btype", b?.idType?.name, String::class.java).bindNullable("bnumber", b?.idNumber, String::class.java)
            .bindNullable("bname", b?.legalName, String::class.java).bindNullable("baddress", b?.address, String::class.java)
            .bindNullable("bemail", b?.email, String::class.java)
            .bindNullable("ext", document.externalId, UUID::class.java).bindNullable("akey", document.accessKey, String::class.java)
            .bindNullable("anumber", document.authorizationNumber, String::class.java)
            .bindNullable("aat", document.authorizedAt?.atOffset(ZoneOffset.UTC), OffsetDateTime::class.java)
            .bind("attempts", document.attempts).bind("next", document.nextAttemptAt.atOffset(ZoneOffset.UTC))
            .bindNullable("error", document.lastError, String::class.java).bind("now", document.updatedAt.atOffset(ZoneOffset.UTC))
            .fetch().awaitRowsUpdated()
        return if (updated == 1L) document.copy(version = document.version + 1) else null
    }

    private fun Readable.toDocument() = TaxDocument(
        invoiceId = get("invoice_id", UUID::class.java)!!,
        organizationId = get("organization_id", UUID::class.java)!!,
        status = TaxDocumentStatus.valueOf(get("status", String::class.java)!!),
        paymentMethod = get("payment_method", String::class.java)!!,
        requestNo = get("request_no", Int::class.javaObjectType)!!,
        issueDate = get("issue_date", LocalDate::class.java),
        buyer = get("buyer_id_type", String::class.java)?.let {
            TaxBuyer(TaxIdType.valueOf(it), get("buyer_id_number", String::class.java)!!, get("buyer_name", String::class.java)!!,
                get("buyer_address", String::class.java)!!, get("buyer_email", String::class.java)!!)
        },
        externalId = get("external_id", UUID::class.java),
        accessKey = get("access_key", String::class.java),
        authorizationNumber = get("authorization_number", String::class.java),
        authorizedAt = get("authorized_at", OffsetDateTime::class.java)?.toInstant(),
        attempts = get("attempts", Int::class.javaObjectType)!!,
        nextAttemptAt = get("next_attempt_at", OffsetDateTime::class.java)!!.toInstant(),
        lastError = get("last_error", String::class.java),
        createdAt = get("created_at", OffsetDateTime::class.java)!!.toInstant(),
        updatedAt = get("updated_at", OffsetDateTime::class.java)!!.toInstant(),
        version = get("version", Long::class.javaObjectType)!!,
    )

    private companion object {
        const val COLS = "invoice_id, organization_id, status, payment_method, request_no, issue_date, buyer_id_type, buyer_id_number, buyer_name, buyer_address, buyer_email, external_id, access_key, authorization_number, authorized_at, attempts, next_attempt_at, last_error, created_at, updated_at, version"

        const val INSERT = """
        INSERT INTO billing.tax_document (invoice_id, organization_id, status, payment_method, request_no, next_attempt_at, created_at, updated_at)
        VALUES (:id, :org, :status, :method, :no, :next, :now, :now)
        ON CONFLICT (invoice_id) DO NOTHING
    """
        const val FIND = "SELECT $COLS FROM billing.tax_document WHERE invoice_id = :id"
        const val LIST_BY_ORG = "SELECT $COLS FROM billing.tax_document WHERE organization_id = :org ORDER BY created_at DESC LIMIT :limit"
        const val LIST_BY_STATUS = """
        SELECT $COLS FROM billing.tax_document
        WHERE CAST(:status AS text) IS NULL OR status = :status
        ORDER BY created_at DESC LIMIT :limit
    """
        const val LIST_DUE = """
        SELECT $COLS FROM billing.tax_document
        WHERE status IN ('PENDING', 'SENT') AND next_attempt_at <= :now
        ORDER BY next_attempt_at LIMIT :limit
    """
        const val UPDATE = """
        UPDATE billing.tax_document
        SET status = :status, request_no = :no, issue_date = :date, buyer_id_type = :btype, buyer_id_number = :bnumber, buyer_name = :bname,
            buyer_address = :baddress, buyer_email = :bemail, external_id = :ext, access_key = :akey, authorization_number = :anumber,
            authorized_at = :aat, attempts = :attempts, next_attempt_at = :next, last_error = :error, updated_at = :now, version = version + 1
        WHERE invoice_id = :id AND version = :v
    """
    }
}
