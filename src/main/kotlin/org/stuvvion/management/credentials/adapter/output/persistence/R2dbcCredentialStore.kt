package org.stuvvion.management.credentials.adapter.output.persistence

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
import org.stuvvion.management.credentials.application.port.output.CredentialStore
import org.stuvvion.management.credentials.domain.model.CredentialChange
import org.stuvvion.management.credentials.domain.model.CredentialChangeAction
import org.stuvvion.management.credentials.domain.model.StoredCredential

class R2dbcCredentialStore(private val db: DatabaseClient) : CredentialStore {

    override suspend fun findAll(): List<StoredCredential> =
        db.sql("SELECT $COLUMNS FROM credentials.credential ORDER BY key").map { r, _ -> r.toCredential() }.flow().toList()

    override suspend fun find(key: String): StoredCredential? =
        db.sql("SELECT $COLUMNS FROM credentials.credential WHERE key = :k FOR UPDATE").bind("k", key).map { r, _ -> r.toCredential() }.awaitOneOrNull()

    override suspend fun save(credential: StoredCredential, expectedVersion: Long): Boolean {
        var spec = db.sql(if (expectedVersion == 0L) INSERT_SQL else UPDATE_SQL).bind("k", credential.key).bind("s", credential.secret).bind("v", credential.value)
            .bind("ver", credential.version).bind("by", credential.updatedBy).bind("at", credential.updatedAt.utc())
        spec = credential.keyId?.let { spec.bind("kid", it) } ?: spec.bindNull("kid", String::class.java)
        spec = credential.hint?.let { spec.bind("h", it) } ?: spec.bindNull("h", String::class.java)
        if (expectedVersion != 0L) spec = spec.bind("expected", expectedVersion)
        return spec.fetch().awaitRowsUpdated() == 1L
    }

    override suspend fun delete(key: String, expectedVersion: Long): Boolean =
        db.sql("DELETE FROM credentials.credential WHERE key = :k AND version = :v").bind("k", key).bind("v", expectedVersion)
            .fetch().awaitRowsUpdated() == 1L

    override suspend fun appendChange(change: CredentialChange) {
        var spec = db.sql(
            "INSERT INTO credentials.credential_change (id, key, action, version, actor_id, reason, hint, value_preview, correlation_id, occurred_at) " +
                "VALUES (:id, :k, :a, :ver, :actor, :reason, :h, :p, :c, :at)",
        ).bind("id", change.id).bind("k", change.key).bind("a", change.action.name).bind("ver", change.version)
            .bind("actor", change.actorId).bind("reason", change.reason).bind("at", change.occurredAt.utc())
        spec = change.hint?.let { spec.bind("h", it) } ?: spec.bindNull("h", String::class.java)
        spec = change.valuePreview?.let { spec.bind("p", it) } ?: spec.bindNull("p", String::class.java)
        spec = change.correlationId?.let { spec.bind("c", it) } ?: spec.bindNull("c", String::class.java)
        spec.fetch().awaitRowsUpdated()
    }

    override suspend fun listChanges(key: String?, before: Pair<Instant, UUID>?, limit: Int): List<CredentialChange> {
        var spec = db.sql(
            "SELECT id, key, action, version, actor_id, reason, hint, value_preview, correlation_id, occurred_at " +
                "FROM credentials.credential_change " +
                "WHERE (CAST(:k AS text) IS NULL OR key = :k) " +
                "AND (CAST(:bt AS timestamptz) IS NULL OR (occurred_at, id) < (CAST(:bt AS timestamptz), CAST(:bid AS uuid))) " +
                "ORDER BY occurred_at DESC, id DESC LIMIT :n",
        ).bind("n", limit.coerceIn(1, 201))
        spec = if (key != null) spec.bind("k", key) else spec.bindNull("k", String::class.java)
        spec = if (before != null) spec.bind("bt", before.first.utc()).bind("bid", before.second)
        else spec.bindNull("bt", OffsetDateTime::class.java).bindNull("bid", UUID::class.java)
        return spec.map { r, _ ->
            CredentialChange(
                id = r.get("id", UUID::class.java)!!,
                key = r.get("key", String::class.java)!!,
                action = CredentialChangeAction.valueOf(r.get("action", String::class.java)!!),
                version = r.get("version", Long::class.javaObjectType)!!,
                actorId = r.get("actor_id", String::class.java)!!,
                reason = r.get("reason", String::class.java)!!,
                hint = r.get("hint", String::class.java),
                valuePreview = r.get("value_preview", String::class.java),
                correlationId = r.get("correlation_id", String::class.java),
                occurredAt = r.get("occurred_at", OffsetDateTime::class.java)!!.toInstant(),
            )
        }.flow().toList()
    }

    private fun Instant.utc(): OffsetDateTime = atOffset(ZoneOffset.UTC)

    private fun Readable.toCredential() = StoredCredential(
        key = get("key", String::class.java)!!,
        secret = get("secret", Boolean::class.javaObjectType)!!,
        value = get("value", String::class.java)!!,
        keyId = get("key_id", String::class.java),
        hint = get("hint", String::class.java),
        version = get("version", Long::class.javaObjectType)!!,
        updatedBy = get("updated_by", String::class.java)!!,
        updatedAt = get("updated_at", OffsetDateTime::class.java)!!.toInstant(),
    )

    private companion object {
        const val COLUMNS = "key, secret, value, key_id, hint, version, updated_by, updated_at"
        const val INSERT_SQL = "INSERT INTO credentials.credential (key, secret, value, key_id, hint, version, updated_by, updated_at) " +
            "VALUES (:k, :s, :v, :kid, :h, :ver, :by, :at) ON CONFLICT (key) DO NOTHING"
        const val UPDATE_SQL = "UPDATE credentials.credential SET secret = :s, value = :v, key_id = :kid, hint = :h, version = :ver, " +
            "updated_by = :by, updated_at = :at WHERE key = :k AND version = :expected"
    }
}
