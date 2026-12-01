package org.stuvvion.management.adminauth.application.port.output

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.adminauth.domain.model.AdminSession

interface AdminSessionRepository {
    suspend fun insert(session: AdminSession)
    suspend fun findById(id: UUID): AdminSession?
    suspend fun findByRefreshHash(hash: String): AdminSession?
    suspend fun findByPreviousRefreshHash(hash: String): AdminSession?
    /** Rotación atómica: solo si el refresh vigente coincide, la sesión no está revocada ni vencida. */
    suspend fun rotate(id: UUID, oldHash: String, newHash: String, now: Instant, newExpiry: Instant): Boolean
    suspend fun revoke(id: UUID, userId: UUID, reason: String, now: Instant): Boolean
    suspend fun revokeAll(userId: UUID, exceptId: UUID?, reason: String, now: Instant): Long
    suspend fun listActive(userId: UUID, now: Instant): List<AdminSession>
    /** Retención: borra sesiones vencidas o revocadas antes de [before]. */
    suspend fun purge(before: Instant): Long
    suspend fun isActive(id: UUID, now: Instant): Boolean
}
