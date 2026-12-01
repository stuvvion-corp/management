package org.stuvvion.management.incidents.application.port.input

import java.util.UUID
import org.stuvvion.management.incidents.domain.model.Incident
import org.stuvvion.management.incidents.domain.model.IncidentStatus
import org.stuvvion.management.shared.domain.model.Actor

interface TransitionIncident {
    suspend fun transition(id: UUID, to: IncidentStatus, note: String?, expectedVersion: Long, actor: Actor, correlationId: String?): Incident
}
