package org.stuvvion.management.tenantauth.application.port.output

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.tenantauth.domain.model.TenantTokenPurpose

interface TenantTokenRepository {
    suspend fun insert(userId: UUID, purpose: TenantTokenPurpose, appKey: String?, tokenHash: String, expiresAt: Instant, now: Instant)
    /** Consumo atómico y de un solo uso. Devuelve el usuario dueño o null si no existe/venció/ya se usó. */
    suspend fun consume(tokenHash: String, purpose: TenantTokenPurpose, now: Instant): UUID?
    /** Consumo de un código SSO: devuelve (usuario, appKey) o null. */
    suspend fun consumeLaunch(tokenHash: String, now: Instant): Pair<UUID, String>?
    /** Devuelve el dueño sin consumirlo. */
    suspend fun peek(tokenHash: String, purpose: TenantTokenPurpose, now: Instant): UUID?
    suspend fun invalidateAll(userId: UUID, purpose: TenantTokenPurpose)
    /** Retención: borra tokens vencidos o usados antes de [before]. */
    suspend fun purge(before: Instant): Long
}
