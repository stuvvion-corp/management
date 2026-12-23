package org.stuvvion.management.serviceauth.application.port.input

import java.util.UUID
import org.stuvvion.management.serviceauth.application.result.ServiceToken

/** Token corto para que una app de primera parte actúe sobre los datos de una organización en otra app, sin que haya una persona conectada. */
interface IssueOrganizationToken {
    /** null si la organización no existe o no está activa. */
    suspend fun issue(clientId: String, organizationId: UUID, correlationId: String?): ServiceToken?
}
