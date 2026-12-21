package org.stuvvion.management.approvals.adapter.output.persistence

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
import org.stuvvion.management.approvals.application.port.output.ApprovalReader
import org.stuvvion.management.approvals.application.port.output.ApprovalRepository
import org.stuvvion.management.approvals.application.query.ListApprovalsQuery
import org.stuvvion.management.approvals.domain.model.ApprovalRequest
import org.stuvvion.management.approvals.domain.model.ApprovalStatus

class R2dbcApprovalRepository(private val db: DatabaseClient) : ApprovalRepository, ApprovalReader {

    override suspend fun insert(approval: ApprovalRequest): ApprovalRequest {
        var spec = db.sql(INSERT)
            .bind("id", approval.id).bind("action", approval.action).bind("tt", approval.targetType).bind("tid", approval.targetId)
            .bind("by", approval.requestedBy).bind("reason", approval.reason).bind("status", approval.status.name)
            .bind("exp", approval.expiresAt.utc()).bind("cat", approval.createdAt.utc()).bind("uat", approval.updatedAt.utc())
        spec = approval.organizationId?.let { spec.bind("org", it) } ?: spec.bindNull("org", UUID::class.java)
        spec = approval.decidedBy?.let { spec.bind("dby", it) } ?: spec.bindNull("dby", String::class.java)
        spec = approval.decidedAt?.let { spec.bind("dat", it.utc()) } ?: spec.bindNull("dat", OffsetDateTime::class.java)
        spec = approval.decisionNote?.let { spec.bind("note", it) } ?: spec.bindNull("note", String::class.java)
        spec.fetch().awaitRowsUpdated()
        return approval
    }

    override suspend fun findById(id: UUID): ApprovalRequest? =
        db.sql("SELECT $COLUMNS FROM approvals.approval_request WHERE id = :id").bind("id", id)
            .map { row, _ -> row.toApproval() }.awaitOneOrNull()

    override suspend fun update(approval: ApprovalRequest, expectedVersion: Long): ApprovalRequest? {
        var spec = db.sql(UPDATE)
            .bind("id", approval.id).bind("status", approval.status.name).bind("uat", approval.updatedAt.utc()).bind("expected", expectedVersion)
        spec = approval.decidedBy?.let { spec.bind("dby", it) } ?: spec.bindNull("dby", String::class.java)
        spec = approval.decidedAt?.let { spec.bind("dat", it.utc()) } ?: spec.bindNull("dat", OffsetDateTime::class.java)
        spec = approval.decisionNote?.let { spec.bind("note", it) } ?: spec.bindNull("note", String::class.java)
        spec = approval.consumedAt?.let { spec.bind("cons", it.utc()) } ?: spec.bindNull("cons", OffsetDateTime::class.java)
        return spec.map { row, _ -> row.toApproval() }.awaitOneOrNull()
    }

    override suspend fun expire(now: Instant): Long =
        db.sql("UPDATE approvals.approval_request SET status = 'EXPIRED', updated_at = :now, version = version + 1 " +
            "WHERE status IN ('PENDING','APPROVED') AND expires_at <= :now")
            .bind("now", now.utc()).fetch().awaitRowsUpdated()

    override suspend fun list(query: ListApprovalsQuery): List<ApprovalRequest> {
        val status = query.status
        val cursor = query.cursor
        val spec = when {
            status != null && cursor != null -> db.sql(LIST_STATUS_AFTER).bind("status", status.name).bind("at", cursor.createdAt.utc()).bind("cid", cursor.id)
            status != null -> db.sql(LIST_STATUS_FIRST).bind("status", status.name)
            cursor != null -> db.sql(LIST_AFTER).bind("at", cursor.createdAt.utc()).bind("cid", cursor.id)
            else -> db.sql(LIST_FIRST)
        }
        return spec.bind("limit", query.limit).map { row, _ -> row.toApproval() }.flow().toList()
    }

    private fun Instant.utc(): OffsetDateTime = atOffset(ZoneOffset.UTC)

    private fun Readable.toApproval() = ApprovalRequest(
        id = get("id", UUID::class.java)!!,
        action = get("action", String::class.java)!!,
        targetType = get("target_type", String::class.java)!!,
        targetId = get("target_id", String::class.java)!!,
        organizationId = get("organization_id", UUID::class.java),
        requestedBy = get("requested_by", String::class.java)!!,
        reason = get("reason", String::class.java)!!,
        status = ApprovalStatus.valueOf(get("status", String::class.java)!!),
        decidedBy = get("decided_by", String::class.java),
        decidedAt = get("decided_at", OffsetDateTime::class.java)?.toInstant(),
        decisionNote = get("decision_note", String::class.java),
        expiresAt = get("expires_at", OffsetDateTime::class.java)!!.toInstant(),
        consumedAt = get("consumed_at", OffsetDateTime::class.java)?.toInstant(),
        createdAt = get("created_at", OffsetDateTime::class.java)!!.toInstant(),
        updatedAt = get("updated_at", OffsetDateTime::class.java)!!.toInstant(),
        version = get("version", Long::class.javaObjectType)!!,
    )

    private companion object {
        const val COLUMNS = "id, action, target_type, target_id, organization_id, requested_by, reason, status, decided_by, decided_at, " +
            "decision_note, expires_at, consumed_at, created_at, updated_at, version"
        const val INSERT = "INSERT INTO approvals.approval_request (id, action, target_type, target_id, organization_id, requested_by, reason, " +
            "status, decided_by, decided_at, decision_note, expires_at, created_at, updated_at, version) " +
            "VALUES (:id, :action, :tt, :tid, :org, :by, :reason, :status, :dby, :dat, :note, :exp, :cat, :uat, 0)"
        const val UPDATE = "UPDATE approvals.approval_request SET status = :status, decided_by = :dby, decided_at = :dat, decision_note = :note, " +
            "consumed_at = :cons, updated_at = :uat, version = version + 1 WHERE id = :id AND version = :expected RETURNING $COLUMNS"
        const val FROM = "SELECT $COLUMNS FROM approvals.approval_request"
        const val LIST_FIRST = "$FROM ORDER BY created_at DESC, id DESC LIMIT :limit"
        const val LIST_AFTER = "$FROM WHERE (created_at, id) < (:at, :cid) ORDER BY created_at DESC, id DESC LIMIT :limit"
        const val LIST_STATUS_FIRST = "$FROM WHERE status = :status ORDER BY created_at DESC, id DESC LIMIT :limit"
        const val LIST_STATUS_AFTER = "$FROM WHERE status = :status AND (created_at, id) < (:at, :cid) ORDER BY created_at DESC, id DESC LIMIT :limit"
    }
}
