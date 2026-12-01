package org.stuvvion.management.adminauth.adapter.output.persistence

import java.time.Instant
import java.util.UUID
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOne
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.stuvvion.management.shared.domain.util.Uuid7
import org.stuvvion.management.adminauth.application.port.output.RecoveryCodeRepository

class R2dbcRecoveryCodeRepository(private val db: DatabaseClient) : RecoveryCodeRepository {

    override suspend fun replaceAll(userId: UUID, hashes: List<String>) {
        deleteAll(userId)
        hashes.forEach {
            db.sql("INSERT INTO adminauth.recovery_code (id, user_id, code_hash) VALUES (:id, :uid, :h)")
                .bind("id", Uuid7.next(Instant.now())).bind("uid", userId).bind("h", it).fetch().awaitRowsUpdated()
        }
    }

    override suspend fun consume(userId: UUID, hash: String): Boolean =
        db.sql("UPDATE adminauth.recovery_code SET used_at = now() WHERE user_id = :uid AND code_hash = :h AND used_at IS NULL")
            .bind("uid", userId).bind("h", hash).fetch().awaitRowsUpdated() == 1L

    override suspend fun remaining(userId: UUID): Int =
        db.sql("SELECT count(*) AS n FROM adminauth.recovery_code WHERE user_id = :uid AND used_at IS NULL").bind("uid", userId)
            .map { r, _ -> r.get("n",  Long::class.javaObjectType)!!.toInt() }.awaitOne()

    override suspend fun deleteAll(userId: UUID) {
        db.sql("DELETE FROM adminauth.recovery_code WHERE user_id = :uid").bind("uid", userId).fetch().awaitRowsUpdated()
    }
}
