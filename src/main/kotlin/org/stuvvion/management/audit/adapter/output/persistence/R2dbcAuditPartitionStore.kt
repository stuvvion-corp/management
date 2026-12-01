package org.stuvvion.management.audit.adapter.output.persistence

import kotlinx.coroutines.reactor.awaitSingle
import org.springframework.r2dbc.core.DatabaseClient
import org.stuvvion.management.audit.application.port.output.AuditPartitionStore

/** Calls the V9 SECURITY DEFINER function: the runtime role lacks DDL permissions. */
class R2dbcAuditPartitionStore(private val db: DatabaseClient) : AuditPartitionStore {
    override suspend fun ensureUpcoming(monthsAhead: Int): Int =
        db.sql("SELECT audit.ensure_upcoming_partitions(:n) AS created")
            .bind("n", monthsAhead)
            .map { row -> row.get("created", Int::class.javaObjectType) ?: 0 }
            .one()
            .awaitSingle()
}
