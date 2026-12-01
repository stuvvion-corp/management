package org.stuvvion.management.incidents.application.port.input

import java.util.UUID
import org.stuvvion.management.incidents.domain.model.IncidentEvent
import org.stuvvion.management.shared.domain.model.Actor

interface CommentIncident {
    suspend fun comment(id: UUID, body: String, actor: Actor, correlationId: String?): IncidentEvent
}
