package org.stuvvion.management.incidents.application.port.input

import java.util.UUID
import org.stuvvion.management.incidents.domain.model.Incident
import org.stuvvion.management.shared.domain.model.Actor

interface AssignIncident {
    suspend fun assign(id: UUID, assignee: String, expectedVersion: Long, actor: Actor, correlationId: String?): Incident
}
