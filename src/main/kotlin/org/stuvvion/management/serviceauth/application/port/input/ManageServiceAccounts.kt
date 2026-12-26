package org.stuvvion.management.serviceauth.application.port.input

import org.stuvvion.management.serviceauth.application.result.CreatedServiceAccount
import org.stuvvion.management.serviceauth.domain.model.ServiceAccount

interface ManageServiceAccounts {
    suspend fun create(actor: String, clientId: String, description: String, scopes: Set<String>, appKey: String?): CreatedServiceAccount
    suspend fun rotate(actor: String, clientId: String, graceSeconds: Long): CreatedServiceAccount?
    suspend fun setEnabled(actor: String, clientId: String, enabled: Boolean): Boolean
    /** Corrige una cuenta mal creada. El client id y el secreto no cambian. Null si no existe. */
    suspend fun update(actor: String, clientId: String, description: String, scopes: Set<String>, appKey: String?): ServiceAccount?
    suspend fun list(): List<ServiceAccount>
}
