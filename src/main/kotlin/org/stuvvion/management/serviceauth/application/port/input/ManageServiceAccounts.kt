package org.stuvvion.management.serviceauth.application.port.input

import org.stuvvion.management.serviceauth.application.result.CreatedServiceAccount
import org.stuvvion.management.serviceauth.domain.model.ServiceAccount

interface ManageServiceAccounts {
    suspend fun create(actor: String, clientId: String, description: String, scopes: Set<String>, appKey: String?): CreatedServiceAccount
    suspend fun rotate(actor: String, clientId: String, graceSeconds: Long): CreatedServiceAccount?
    suspend fun setEnabled(actor: String, clientId: String, enabled: Boolean): Boolean
    suspend fun list(): List<ServiceAccount>
}
