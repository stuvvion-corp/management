package org.stuvvion.management.incidents.application.port.input

import org.stuvvion.management.incidents.application.command.CreateIncidentCommand
import org.stuvvion.management.incidents.domain.model.Incident
import org.stuvvion.management.shared.domain.model.Actor

interface CreateIncident {
    suspend fun create(command: CreateIncidentCommand, actor: Actor, correlationId: String?): Incident
}
