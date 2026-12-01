package org.stuvvion.management.impersonation.adapter.output.persistence

import io.r2dbc.spi.Readable
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.dao.DuplicateKeyException
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOneOrNull
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.impersonation.application.port.output.ImpersonationReader
import org.stuvvion.management.impersonation.application.port.output.ImpersonationRepository
import org.stuvvion.management.impersonation.application.query.ListImpersonationsQuery
import org.stuvvion.management.impersonation.domain.model.ImpersonationSession
import org.stuvvion.management.impersonation.domain.model.ImpersonationStatus
import org.stuvvion.management.shared.domain.exception.ConflictException

class R2dbcImpersonationRepository(private val db: DatabaseClient) : ImpersonationRepository, ImpersonationReader {

    override suspend fun insert(session: ImpersonationSession): ImpersonationSession {
        try {
            var spec = db.sql(INSERT)
                .bind("id", session.id).bind("actor", session.actorId).bind("user", session.targetUserId).bind("org", session.organizationId)
                .bind("app", session.appKey).bind("reason", session.reason).bind("status", session.status.name).bind("hash", session.tokenHash)
                .bind("started", session.startedAt.utc()).bind("expires", session.expiresAt.utc())
            spec = session.deviceInfo?.let { spec.bind("device", it) } ?: spec.bindNull("device", String::class.java)
            spec = session.approvalId?.let { spec.bind("approval", it) } ?: spec.bindNull("approval", UUID::class.java)
            spec.fetch().awaitRowsUpdated()
        } catch (e: DuplicateKeyException) {
            throw ConflictException("an impersonation session is already active for this administrator")
        }
        return session
    }

    override suspend fun findById(id: UUID): ImpersonationSession? =
        db.sql("$SELECT WHERE id = :id").bind("id", id).map { row, _ -> row.toSession() }.awaitOneOrNull()

    override suspend fun findByTokenHash(hash: String): ImpersonationSession? =
        db.sql("$SELECT WHERE token_hash = :hash").bind("hash", hash).map { row, _ -> row.toSession() }.awaitOneOrNull()

    override suspend fun close(session: ImpersonationSession): ImpersonationSession? =
        db.sql("UPDATE impersonation.session SET status = :status, ended_at = :at, ended_by = :by WHERE id = :id AND status = 'ACTIVE' RETURNING $COLUMNS")
            .bind("id", session.id).bind("status", session.status.name).bind("at", checkNotNull(session.endedAt).utc())
            .bind("by", checkNotNull(session.endedBy)).map { row, _ -> row.toSession() }.awaitOneOrNull()

    override suspend fun expireDue(now: Instant): Long =
        db.sql("UPDATE impersonation.session SET status = 'EXPIRED', ended_at = expires_at WHERE status = 'ACTIVE' AND expires_at <= :now")
            .bind("now", now.utc()).fetch().awaitRowsUpdated()

    override suspend fun list(query: ListImpersonationsQuery): List<ImpersonationSession> {
        val org = query.organizationId
        val cursor = query.cursor
        val spec = when {
            org != null && cursor != null -> db.sql(LIST_ORG_AFTER).bind("org", org).bind("at", cursor.startedAt.utc()).bind("cid", cursor.id)
            org != null -> db.sql(LIST_ORG_FIRST).bind("org", org)
            cursor != null -> db.sql(LIST_AFTER).bind("at", cursor.startedAt.utc()).bind("cid", cursor.id)
            else -> db.sql(LIST_FIRST)
        }
        return spec.bind("limit", query.limit).map { row, _ -> row.toSession() }.flow().toList()
    }

    private fun Instant.utc(): OffsetDateTime = atOffset(ZoneOffset.UTC)

    private fun Readable.toSession() = ImpersonationSession(
        id = get("id", UUID::class.java)!!,
        actorId = get("actor_id", String::class.java)!!,
        targetUserId = get("target_user_id", String::class.java)!!,
        organizationId = get("organization_id", UUID::class.java)!!,
        appKey = get("app_key", String::class.java)!!,
        reason = get("reason", String::class.java)!!,
        status = ImpersonationStatus.valueOf(get("status", String::class.java)!!),
        tokenHash = get("token_hash", String::class.java)!!,
        deviceInfo = get("device_info", String::class.java),
        approvalId = get("approval_id", UUID::class.java),
        startedAt = get("started_at", OffsetDateTime::class.java)!!.toInstant(),
        expiresAt = get("expires_at", OffsetDateTime::class.java)!!.toInstant(),
        endedAt = get("ended_at", OffsetDateTime::class.java)?.toInstant(),
        endedBy = get("ended_by", String::class.java),
    )

    private companion object {
        const val COLUMNS = "id, actor_id, target_user_id, organization_id, app_key, reason, status, token_hash, device_info, approval_id, " +
            "started_at, expires_at, ended_at, ended_by"
        const val SELECT = "SELECT $COLUMNS FROM impersonation.session"
        const val INSERT = "INSERT INTO impersonation.session (id, actor_id, target_user_id, organization_id, app_key, reason, status, token_hash, " +
            "device_info, approval_id, started_at, expires_at) VALUES (:id, :actor, :user, :org, :app, :reason, :status, :hash, :device, :approval, :started, :expires)"
        const val ORDER = "ORDER BY started_at DESC, id DESC LIMIT :limit"
        const val LIST_FIRST = "$SELECT $ORDER"
        const val LIST_AFTER = "$SELECT WHERE (started_at, id) < (:at, :cid) $ORDER"
        const val LIST_ORG_FIRST = "$SELECT WHERE organization_id = :org $ORDER"
        const val LIST_ORG_AFTER = "$SELECT WHERE organization_id = :org AND (started_at, id) < (:at, :cid) $ORDER"
    }
}
