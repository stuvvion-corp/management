package org.stuvvion.management.integrations.application.port.input

import java.util.UUID
import org.stuvvion.management.integrations.domain.model.IntegrationInstall
import org.stuvvion.management.shared.domain.model.Actor

interface RequestInstall {
    /** Valida compatibilidad, organización activa y entitlement; congela las condiciones; autoriza el pago si corresponde. */
    suspend fun request(key: String, organizationId: UUID, appKey: String, actor: Actor, correlationId: String?): IntegrationInstall
}
