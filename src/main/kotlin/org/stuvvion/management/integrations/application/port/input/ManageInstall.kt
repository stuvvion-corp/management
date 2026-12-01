package org.stuvvion.management.integrations.application.port.input

import java.util.UUID
import org.stuvvion.management.integrations.domain.model.IntegrationInstall
import org.stuvvion.management.shared.domain.model.Actor

interface ManageInstall {
    suspend fun confirmPayment(id: UUID, reference: String, expectedVersion: Long, actor: Actor, correlationId: String?): IntegrationInstall
    suspend fun reject(id: UUID, expectedVersion: Long, actor: Actor, correlationId: String?): IntegrationInstall
    /** `organizationScope` no nulo: un tenant solo puede desactivar lo suyo (otro id responde NotFound). */
    suspend fun disable(id: UUID, organizationScope: UUID?, expectedVersion: Long, actor: Actor, correlationId: String?): IntegrationInstall
    suspend fun setConfigRef(id: UUID, organizationScope: UUID, configRef: String?, expectedVersion: Long, actor: Actor, correlationId: String?): IntegrationInstall
}
