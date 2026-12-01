package org.stuvvion.management.tenantauth.application.port.output

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.tenantauth.domain.model.TenantSession

interface TenantSessionRepository {
    suspend fun insert(session: TenantSession)
    suspend fun findByRefreshHash(hash: String): TenantSession?
    suspend fun findByPreviousRefreshHash(hash: String): TenantSession?
    /** Rotación atómica: solo si el refresh vigente coincide, la sesión no está revocada ni vencida. */
    suspend fun rotate(id: UUID, oldHash: String, newHash: String, now: Instant, newExpiry: Instant): Boolean
    suspend fun revoke(id: UUID, userId: UUID, reason: String, now: Instant): Boolean
    suspend fun revokeAll(userId: UUID, exceptId: UUID?, reason: String, now: Instant): Long
    /** Retención: borra sesiones vencidas o revocadas antes de [before]. */
    suspend fun purge(before: Instant): Long
    suspend fun isActive(id: UUID, now: Instant): Boolean
}
