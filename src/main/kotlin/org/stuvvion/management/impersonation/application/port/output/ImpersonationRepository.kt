package org.stuvvion.management.impersonation.application.port.output

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.impersonation.domain.model.ImpersonationSession

interface ImpersonationRepository {
    suspend fun insert(session: ImpersonationSession): ImpersonationSession
    suspend fun findById(id: UUID): ImpersonationSession?
    suspend fun findByTokenHash(hash: String): ImpersonationSession?
    /** Cierra una sesión ACTIVE; null si ya no estaba activa. */
    suspend fun close(session: ImpersonationSession): ImpersonationSession?
    suspend fun expireDue(now: Instant): Long
}
