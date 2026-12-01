package org.stuvvion.management.adminauth.adapter.output.persistence

import java.util.UUID
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOneOrNull
import org.stuvvion.management.adminauth.api.PlatformAdminLookup

class R2dbcPlatformAdminLookup(private val db: DatabaseClient) : PlatformAdminLookup {
    override suspend fun isPlatformAdmin(subjectId: String): Boolean {
        val id = runCatching { UUID.fromString(subjectId) }.getOrNull() ?: return false
        return db.sql("SELECT 1 AS one FROM adminauth.admin_user WHERE id = :id").bind("id", id)
            .map { _, _ -> 1 }.awaitOneOrNull() != null
    }
}
