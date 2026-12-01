package org.stuvvion.management.integrations.application.port.input

import org.stuvvion.management.integrations.domain.model.Integration
import org.stuvvion.management.shared.domain.model.Actor

interface RetireIntegration {
    suspend fun retire(key: String, expectedVersion: Long, actor: Actor, correlationId: String?): Integration
}
