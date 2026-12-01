package org.stuvvion.management.adminauth.application.port.output

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.adminauth.domain.model.AdminUser

interface AdminUserRepository {
    suspend fun findByEmail(email: String): AdminUser?
    suspend fun findById(id: UUID): AdminUser?
    suspend fun insert(user: AdminUser)
    suspend fun update(user: AdminUser)

    /** Atomic: increments the failed-attempt counter and, at [maxAttempts], locks the account and resets the counter. */
    suspend fun registerFailedLogin(id: UUID, maxAttempts: Int, lockedUntil: Instant, now: Instant)
    suspend fun registerSuccessfulLogin(id: UUID, now: Instant)
    suspend fun list(limit: Int): List<AdminUser>
    suspend fun count(): Long
    suspend fun countActiveWithRole(role: String): Long
}
