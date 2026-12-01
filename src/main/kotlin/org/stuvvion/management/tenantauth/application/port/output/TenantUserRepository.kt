package org.stuvvion.management.tenantauth.application.port.output

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.tenantauth.domain.model.TenantUser

interface TenantUserRepository {
    suspend fun findByEmail(email: String): TenantUser?
    suspend fun findById(id: UUID): TenantUser?
    suspend fun insert(user: TenantUser)
    suspend fun update(user: TenantUser)

    /** Atomic: increments the failed-attempt counter and, at [maxAttempts], locks the account and resets the counter. */
    suspend fun registerFailedLogin(id: UUID, maxAttempts: Int, lockedUntil: Instant, now: Instant)
    suspend fun registerSuccessfulLogin(id: UUID, now: Instant)
    suspend fun listByOrganization(organizationId: UUID, limit: Int): List<TenantUser>
}
