package org.stuvvion.management.organizations.api

import java.util.UUID
import org.stuvvion.management.organizations.api.model.OrganizationRef

/** Alta de organizaciones de clientes (autoservicio) y consulta puntual. El slug lo genera el contexto a partir del nombre. */
interface OrganizationProvisioner {
    suspend fun createForCustomer(name: String, actorId: String, correlationId: String?): OrganizationRef

    suspend fun find(id: UUID): OrganizationRef?
}
