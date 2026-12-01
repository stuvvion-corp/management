package org.stuvvion.management.tenantauth.adapter.output.persistence

import java.time.Instant
import java.util.UUID
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOneOrNull
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.stuvvion.management.shared.domain.util.Uuid7
import org.stuvvion.management.tenantauth.application.port.output.TenantTokenRepository
import org.stuvvion.management.tenantauth.domain.model.TenantTokenPurpose

class R2dbcTenantTokenRepository(private val db: DatabaseClient) : TenantTokenRepository {

    override suspend fun insert(userId: UUID, purpose: TenantTokenPurpose, appKey: String?, tokenHash: String, expiresAt: Instant, now: Instant) {
        db.sql(
            "INSERT INTO tenantauth.one_time_token (id, user_id, purpose, app_key, token_hash, expires_at, created_at) " +
                "VALUES (:id, :uid, :p, :app, :h, :exp, :cat)",
        )
            .bind("id", Uuid7.next(now)).bind("uid", userId).bind("p", purpose.name).bindOrNull("app", appKey, String::class.java)
            .bind("h", tokenHash).bind("exp", expiresAt.utc()).bind("cat", now.utc()).fetch().awaitRowsUpdated()
    }

    override suspend fun consume(tokenHash: String, purpose: TenantTokenPurpose, now: Instant): UUID? =
        db.sql("UPDATE tenantauth.one_time_token SET used_at = :now WHERE token_hash = :h AND purpose = :p AND used_at IS NULL AND expires_at > :now RETURNING user_id")
            .bind("h", tokenHash).bind("p", purpose.name).bind("now", now.utc())
            .map { r, _ -> r.get("user_id", UUID::class.java)!! }.awaitOneOrNull()

    override suspend fun consumeLaunch(tokenHash: String, now: Instant): Pair<UUID, String>? =
        db.sql("UPDATE tenantauth.one_time_token SET used_at = :now WHERE token_hash = :h AND purpose = 'APP_LAUNCH' AND used_at IS NULL AND expires_at > :now RETURNING user_id, app_key")
            .bind("h", tokenHash).bind("now", now.utc())
            .map { r, _ -> r.get("user_id", UUID::class.java)!! to r.get("app_key", String::class.java)!! }.awaitOneOrNull()

    override suspend fun peek(tokenHash: String, purpose: TenantTokenPurpose, now: Instant): UUID? =
        db.sql("SELECT user_id FROM tenantauth.one_time_token WHERE token_hash = :h AND purpose = :p AND used_at IS NULL AND expires_at > :now")
            .bind("h", tokenHash).bind("p", purpose.name).bind("now", now.utc())
            .map { r, _ -> r.get("user_id", UUID::class.java)!! }.awaitOneOrNull()

    override suspend fun invalidateAll(userId: UUID, purpose: TenantTokenPurpose) {
        db.sql("DELETE FROM tenantauth.one_time_token WHERE user_id = :uid AND purpose = :p").bind("uid", userId).bind("p", purpose.name).fetch().awaitRowsUpdated()
    }

    override suspend fun purge(before: Instant): Long =
        db.sql("DELETE FROM tenantauth.one_time_token WHERE expires_at < :b OR (used_at IS NOT NULL AND used_at < :b)").bind("b", before.utc()).fetch().awaitRowsUpdated()
}
