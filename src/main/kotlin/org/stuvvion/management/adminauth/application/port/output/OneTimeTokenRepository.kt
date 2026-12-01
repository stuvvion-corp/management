package org.stuvvion.management.adminauth.application.port.output

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.adminauth.domain.model.TokenPurpose

interface OneTimeTokenRepository {
    suspend fun insert(userId: UUID, purpose: TokenPurpose, tokenHash: String, expiresAt: Instant, now: Instant)
    /** Consumo atómico y de un solo uso. Devuelve el usuario dueño del token o null si no existe/venció/ya se usó. */
    suspend fun consume(tokenHash: String, purpose: TokenPurpose, now: Instant): UUID?
    /** Devuelve el dueño sin consumirlo (para validar un desafío MFA con reintentos). */
    suspend fun peek(tokenHash: String, purpose: TokenPurpose, now: Instant): UUID?
    /** Retención: borra tokens vencidos o usados antes de [before]. */
    suspend fun purge(before: Instant): Long
    suspend fun invalidateAll(userId: UUID, purpose: TokenPurpose)
}
