package org.stuvvion.management.shared.adapter.output.lock

import java.util.UUID
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOneOrNull
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.stuvvion.management.shared.application.DistributedLock

/** Candado por arrendamiento en PostgreSQL (tabla ops.scheduler_lock). Usa el reloj de la BD, no el de cada instancia. */
class R2dbcDistributedLock(private val db: DatabaseClient) : DistributedLock {
    private val owner = UUID.randomUUID().toString()

    override suspend fun <T : Any> runExclusive(name: String, leaseSeconds: Long, block: suspend () -> T): T? {
        val acquired = db.sql(
            "INSERT INTO ops.scheduler_lock (name, owner, locked_until) VALUES (:n, :o, now() + (:lease * interval '1 second')) " +
                "ON CONFLICT (name) DO UPDATE SET owner = EXCLUDED.owner, locked_until = EXCLUDED.locked_until " +
                "WHERE ops.scheduler_lock.locked_until < now() RETURNING owner",
        ).bind("n", name).bind("o", owner).bind("lease", leaseSeconds)
            .map { r, _ -> requireNotNull(r.get("owner", String::class.java)) { "scheduler_lock.owner nulo" } }
            .awaitOneOrNull()
        if (acquired != owner) return null
        try {
            return block()
        } finally {
            withContext(NonCancellable) {
                db.sql("UPDATE ops.scheduler_lock SET locked_until = now() WHERE name = :n AND owner = :o")
                    .bind("n", name).bind("o", owner).fetch().awaitRowsUpdated()
            }
        }
    }
}
