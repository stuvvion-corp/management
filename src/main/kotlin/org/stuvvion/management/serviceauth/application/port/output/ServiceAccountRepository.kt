package org.stuvvion.management.serviceauth.application.port.output

import java.time.Instant
import org.stuvvion.management.serviceauth.domain.model.ServiceAccount

interface ServiceAccountRepository {
    suspend fun findByClientId(clientId: String): ServiceAccount?
    suspend fun list(limit: Int): List<ServiceAccount>
    suspend fun insert(account: ServiceAccount)

    /** Single atomic statement: increments the counter and, at the threshold, locks the account and resets the counter. */
    suspend fun registerFailure(clientId: String, maxAttempts: Int, lockedUntil: Instant, now: Instant)
    suspend fun registerSuccess(clientId: String, now: Instant)

    /** Replaces the secret; the old one stays valid until [previousValidUntil] (null = revoke immediately). */
    suspend fun rotateSecret(clientId: String, newHash: String, previousValidUntil: Instant?, now: Instant): Boolean
    suspend fun update(clientId: String, description: String, scopes: Set<String>, appKey: String?, now: Instant): Boolean
    suspend fun setEnabled(clientId: String, enabled: Boolean, now: Instant): Boolean
}
