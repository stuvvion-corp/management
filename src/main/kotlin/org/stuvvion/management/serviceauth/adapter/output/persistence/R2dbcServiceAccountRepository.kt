package org.stuvvion.management.serviceauth.adapter.output.persistence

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
import org.stuvvion.management.serviceauth.application.port.output.ServiceAccountRepository
import org.stuvvion.management.serviceauth.domain.model.ServiceAccount

class R2dbcServiceAccountRepository(private val db: DatabaseClient) : ServiceAccountRepository {

    override suspend fun findByClientId(clientId: String): ServiceAccount? =
        db.sql("SELECT $COLUMNS FROM serviceauth.service_account WHERE client_id = :c")
            .bind("c", clientId)
            .map { r, _ -> r.toAccount() }.awaitOneOrNull()

    override suspend fun list(limit: Int): List<ServiceAccount> =
        db.sql("SELECT $COLUMNS FROM serviceauth.service_account ORDER BY client_id LIMIT :n")
            .bind("n", limit.coerceIn(1, 500))
            .map { r, _ -> r.toAccount() }.flow().toList()

    override suspend fun insert(account: ServiceAccount) {
        var spec = db.sql(
            "INSERT INTO serviceauth.service_account (id, client_id, description, secret_hash, scopes, app_key, enabled, created_at, updated_at) " +
                    "VALUES (:id, :c, :d, :h, :s, :a, :e, :cat, :uat)",
        ).bind("id", account.id).bind("c", account.clientId)
            .bind("d", account.description)
            .bind("h", account.secretHash)
            .bind("s", account.scopes.sorted().toTypedArray())
            .bind("e", account.enabled)
            .bind("cat", account.createdAt.utc())
            .bind("uat", account.updatedAt.utc())
        spec = if (account.appKey == null) spec.bindNull("a", String::class.java) else spec.bind("a", account.appKey)
        spec.fetch().awaitRowsUpdated()
    }

    override suspend fun registerFailure(clientId: String, maxAttempts: Int, lockedUntil: Instant, now: Instant) {
        db.sql(
            "UPDATE serviceauth.service_account SET " +
                    "locked_until = CASE WHEN failed_attempts + 1 >= :max THEN :until ELSE locked_until END, " +
                    "failed_attempts = CASE WHEN failed_attempts + 1 >= :max THEN 0 ELSE failed_attempts + 1 END, " +
                    "updated_at = :now WHERE client_id = :c",
        ).bind("max", maxAttempts)
            .bind("until", lockedUntil.utc())
            .bind("now", now.utc())
            .bind("c", clientId).fetch().awaitRowsUpdated()
    }

    override suspend fun registerSuccess(clientId: String, now: Instant) {
        db.sql("UPDATE serviceauth.service_account SET failed_attempts = 0, locked_until = NULL, last_used_at = :now WHERE client_id = :c")
            .bind("now", now.utc())
            .bind("c", clientId).fetch().awaitRowsUpdated()
    }

    override suspend fun rotateSecret(clientId: String, newHash: String, previousValidUntil: Instant?, now: Instant): Boolean {
        val spec = db.sql(
            "UPDATE serviceauth.service_account SET " +
                    "previous_secret_hash = CASE WHEN CAST(:pv AS timestamptz) IS NULL THEN NULL ELSE secret_hash END, " +
                    "previous_valid_until = CAST(:pv AS timestamptz), secret_hash = :h, failed_attempts = 0, " +
                    "locked_until = NULL, rotated_at = :now, updated_at = :now " +
                    "WHERE client_id = :c",
        )
            .bind("h", newHash)
            .bind("now", now.utc())
            .bind("c", clientId)
        val bound = if (previousValidUntil == null) {
            spec.bindNull("pv", OffsetDateTime::class.java)
        } else {
            spec.bind("pv", previousValidUntil.utc())
        }
        return bound.fetch().awaitRowsUpdated() > 0
    }

    override suspend fun update(clientId: String, description: String, scopes: Set<String>, appKey: String?, now: Instant): Boolean {
        val spec = db.sql("UPDATE serviceauth.service_account SET description = :d, scopes = :s, app_key = :a, updated_at = :now WHERE client_id = :c")
            .bind("d", description).bind("s", scopes.sorted().toTypedArray()).bind("now", now.utc()).bind("c", clientId)
        val bound = if (appKey == null) spec.bindNull("a", String::class.java) else spec.bind("a", appKey)
        return bound.fetch().awaitRowsUpdated() > 0
    }

    override suspend fun setEnabled(clientId: String, enabled: Boolean, now: Instant): Boolean =
        db.sql("UPDATE serviceauth.service_account SET enabled = :e, updated_at = :now WHERE client_id = :c")
            .bind("e", enabled)
            .bind("now", now.utc())
            .bind("c", clientId).fetch().awaitRowsUpdated() > 0

    private fun Instant.utc(): OffsetDateTime = atOffset(ZoneOffset.UTC)
    private fun Readable.instant(name: String): Instant? = get(name, OffsetDateTime::class.java)?.toInstant()

    private fun Readable.toAccount() = ServiceAccount(
        id = get("id", UUID::class.java)!!,
        clientId = get("client_id", String::class.java)!!,
        description = get("description", String::class.java)!!,
        secretHash = get("secret_hash", String::class.java)!!,
        previousSecretHash = get("previous_secret_hash", String::class.java),
        previousValidUntil = instant("previous_valid_until"),
        scopes = get("scopes", Array<String>::class.java)!!.toSet(),
        appKey = get("app_key", String::class.java),
        enabled = get("enabled", Boolean::class.javaObjectType)!!,
        failedAttempts = get("failed_attempts", Int::class.javaObjectType)!!,
        lockedUntil = instant("locked_until"), lastUsedAt = instant("last_used_at"),
        rotatedAt = instant("rotated_at"),
        createdAt = instant("created_at")!!, updatedAt = instant("updated_at")!!,
    )

    private companion object {
        const val COLUMNS = "id, client_id, description, secret_hash, previous_secret_hash, previous_valid_until, scopes, app_key, enabled, " +
                "failed_attempts, locked_until, last_used_at, rotated_at, created_at, updated_at"
    }
}
