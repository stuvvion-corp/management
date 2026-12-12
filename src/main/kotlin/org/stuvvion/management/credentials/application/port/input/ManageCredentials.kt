package org.stuvvion.management.credentials.application.port.input

import org.stuvvion.management.credentials.application.result.CredentialChangePage
import org.stuvvion.management.credentials.application.result.CredentialView
import org.stuvvion.management.credentials.domain.model.CredentialChange
import org.stuvvion.management.shared.domain.model.Actor

interface ManageCredentials {
    /** Every known credential with its masked state. Secret values are never returned. */
    suspend fun list(): List<CredentialView>

    /** Saves a value from Manager. [expectedVersion]: the version the administrator saw (0 = none saved yet); null skips the check. */
    suspend fun set(actor: Actor, key: String, value: String, reason: String, expectedVersion: Long?, correlationId: String?): CredentialView

    /** Removes the saved value, so the environment (`.env`) value applies again. */
    suspend fun clear(actor: Actor, key: String, reason: String, expectedVersion: Long?, correlationId: String?): CredentialView

    suspend fun history(key: String?, cursor: CredentialChangePage.Cursor?, limit: Int): CredentialChangePage
}
