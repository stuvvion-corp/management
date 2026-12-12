package org.stuvvion.management.credentials.application.port.output

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.credentials.domain.model.CredentialChange
import org.stuvvion.management.credentials.domain.model.StoredCredential

interface CredentialStore {
    suspend fun findAll(): List<StoredCredential>
    suspend fun find(key: String): StoredCredential?

    /** Inserts (when [expectedVersion] is 0) or updates the row only if its version is still [expectedVersion]. False = conflict. */
    suspend fun save(credential: StoredCredential, expectedVersion: Long): Boolean

    /** Deletes the row only if its version is still [expectedVersion]. False = conflict or missing. */
    suspend fun delete(key: String, expectedVersion: Long): Boolean

    suspend fun appendChange(change: CredentialChange)

    /** Newest first; [before] is the (occurredAt, id) cursor of the last item of the previous page. */
    suspend fun listChanges(key: String?, before: Pair<Instant, UUID>?, limit: Int): List<CredentialChange>
}
