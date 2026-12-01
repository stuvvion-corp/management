package org.stuvvion.management.integrations.application.port.input

import org.stuvvion.management.integrations.application.command.CreateIntegrationCommand
import org.stuvvion.management.integrations.domain.model.Integration
import org.stuvvion.management.shared.domain.model.Actor

interface CreateIntegration {
    suspend fun create(command: CreateIntegrationCommand, actor: Actor, correlationId: String?): Integration
}
