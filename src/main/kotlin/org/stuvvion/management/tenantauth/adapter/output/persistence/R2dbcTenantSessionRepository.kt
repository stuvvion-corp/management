package org.stuvvion.management.tenantauth.adapter.output.persistence

import io.r2dbc.spi.Readable
import java.time.Instant
import java.util.UUID
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOne
import org.springframework.r2dbc.core.awaitOneOrNull
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.stuvvion.management.tenantauth.application.port.output.TenantSessionRepository
import org.stuvvion.management.tenantauth.domain.model.TenantSession

class R2dbcTenantSessionRepository(private val db: DatabaseClient) : TenantSessionRepository {

    override suspend fun insert(session: TenantSession) {
        db.sql(
            "INSERT INTO tenantauth.session (id, user_id, refresh_hash, ip, user_agent, created_at, last_used_at, expires_at) " +
                "VALUES (:id, :uid, :rh, :ip, :ua, :cat, :lu, :exp)",
        )
            .bind("id", session.id)
            .bind("uid", session.userId)
            .bind("rh", session.refreshHash)
            .bindOrNull("ip", session.ip, String::class.java)
            .bindOrNull("ua", session.userAgent, String::class.java)
            .bind("cat", session.createdAt.utc())
            .bind("lu", session.lastUsedAt.utc())
            .bind("exp", session.expiresAt.utc())
            .fetch().awaitRowsUpdated()
    }

    override suspend fun findByRefreshHash(hash: String): TenantSession? =
        db.sql("SELECT $COLUMNS FROM tenantauth.session WHERE refresh_hash = :h")
            .bind("h", hash)
            .map { r, _ -> r.toSession() }.awaitOneOrNull()

    override suspend fun findByPreviousRefreshHash(hash: String): TenantSession? =
        db.sql("SELECT $COLUMNS FROM tenantauth.session WHERE previous_refresh_hash = :h")
            .bind("h", hash)
            .map { r, _ -> r.toSession() }.awaitOneOrNull()

    override suspend fun rotate(id: UUID, oldHash: String, newHash: String, now: Instant, newExpiry: Instant): Boolean =
        db.sql(
            "UPDATE tenantauth.session SET previous_refresh_hash = refresh_hash, refresh_hash = :new, last_used_at = :now, expires_at = :exp " +
                "WHERE id = :id AND refresh_hash = :old AND revoked_at IS NULL AND expires_at > :now",
        ).bind("id", id)
            .bind("old", oldHash)
            .bind("new", newHash)
            .bind("now", now.utc())
            .bind("exp", newExpiry.utc())
            .fetch().awaitRowsUpdated() == 1L

    override suspend fun revoke(id: UUID, userId: UUID, reason: String, now: Instant): Boolean =
        db.sql("UPDATE tenantauth.session SET revoked_at = :now, revoked_reason = :r WHERE id = :id AND user_id = :uid AND revoked_at IS NULL")
            .bind("id", id)
            .bind("uid", userId)
            .bind("r", reason)
            .bind("now", now.utc())
            .fetch().awaitRowsUpdated() == 1L

    override suspend fun revokeAll(userId: UUID, exceptId: UUID?, reason: String, now: Instant): Long =
        db.sql("UPDATE tenantauth.session SET revoked_at = :now, revoked_reason = :r WHERE user_id = :uid AND revoked_at IS NULL AND (CAST(:except AS uuid) IS NULL OR id <> CAST(:except AS uuid))")
            .bind("uid", userId)
            .bind("r", reason)
            .bind("now", now.utc())
            .bindOrNull("except", exceptId, UUID::class.java)
            .fetch().awaitRowsUpdated()

    override suspend fun purge(before: Instant): Long =
        db.sql("DELETE FROM tenantauth.session WHERE (revoked_at IS NOT NULL AND revoked_at < :b) OR expires_at < :b")
            .bind("b", before.utc()).fetch().awaitRowsUpdated()

    override suspend fun isActive(id: UUID, now: Instant): Boolean =
        db.sql("SELECT EXISTS (SELECT 1 FROM tenantauth.session WHERE id = :id AND revoked_at IS NULL AND expires_at > :now) AS ok")
            .bind("id", id)
            .bind("now", now.utc())
            .map { r, _ -> r.get("ok", Boolean::class.javaObjectType)!! }.awaitOne()

    private fun Readable.toSession() = TenantSession(
        id = get("id", UUID::class.java)!!,
        userId = get("user_id", UUID::class.java)!!,
        refreshHash = get("refresh_hash", String::class.java)!!,
        previousRefreshHash = get("previous_refresh_hash", String::class.java),
        ip = get("ip", String::class.java),
        userAgent = get("user_agent", String::class.java),
        createdAt = instant("created_at")!!,
        lastUsedAt = instant("last_used_at")!!,
        expiresAt = instant("expires_at")!!,
        revokedAt = instant("revoked_at"),
    )

    private companion object {
        const val COLUMNS = "id, user_id, refresh_hash, previous_refresh_hash, ip, user_agent, created_at, last_used_at, expires_at, revoked_at"
    }
}
