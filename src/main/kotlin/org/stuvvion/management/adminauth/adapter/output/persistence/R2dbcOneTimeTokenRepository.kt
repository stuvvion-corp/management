package org.stuvvion.management.adminauth.adapter.output.persistence

import java.time.Instant
import java.util.UUID
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOneOrNull
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.stuvvion.management.shared.domain.util.Uuid7
import org.stuvvion.management.adminauth.application.port.output.OneTimeTokenRepository
import org.stuvvion.management.adminauth.domain.model.TokenPurpose

class R2dbcOneTimeTokenRepository(private val db: DatabaseClient) : OneTimeTokenRepository {

    override suspend fun insert(userId: UUID, purpose: TokenPurpose, tokenHash: String, expiresAt: Instant, now: Instant) {
        db.sql("INSERT INTO adminauth.one_time_token (id, user_id, purpose, token_hash, expires_at, created_at) VALUES (:id, :uid, :p, :h, :exp, :cat)")
            .bind("id", Uuid7.next(now)).bind("uid", userId).bind("p", purpose.name).bind("h", tokenHash)
            .bind("exp", expiresAt.utc()).bind("cat", now.utc()).fetch().awaitRowsUpdated()
    }

    override suspend fun consume(tokenHash: String, purpose: TokenPurpose, now: Instant): UUID? =
        db.sql("UPDATE adminauth.one_time_token SET used_at = :now WHERE token_hash = :h AND purpose = :p AND used_at IS NULL AND expires_at > :now RETURNING user_id")
            .bind("h", tokenHash).bind("p", purpose.name).bind("now", now.utc())
            .map { r, _ -> r.get("user_id", UUID::class.java)!! }.awaitOneOrNull()

    override suspend fun peek(tokenHash: String, purpose: TokenPurpose, now: Instant): UUID? =
        db.sql("SELECT user_id FROM adminauth.one_time_token WHERE token_hash = :h AND purpose = :p AND used_at IS NULL AND expires_at > :now")
            .bind("h", tokenHash).bind("p", purpose.name).bind("now", now.utc())
            .map { r, _ -> r.get("user_id", UUID::class.java)!! }.awaitOneOrNull()

    override suspend fun purge(before: Instant): Long =
        db.sql("DELETE FROM adminauth.one_time_token WHERE expires_at < :b OR (used_at IS NOT NULL AND used_at < :b)").bind("b", before.utc()).fetch().awaitRowsUpdated()

    override suspend fun invalidateAll(userId: UUID, purpose: TokenPurpose) {
        db.sql("DELETE FROM adminauth.one_time_token WHERE user_id = :uid AND purpose = :p").bind("uid", userId).bind("p", purpose.name).fetch().awaitRowsUpdated()
    }
}
