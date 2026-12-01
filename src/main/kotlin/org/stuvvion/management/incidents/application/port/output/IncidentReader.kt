package org.stuvvion.management.incidents.application.port.output

import java.util.UUID
import org.stuvvion.management.incidents.application.query.ListIncidentsQuery
import org.stuvvion.management.incidents.domain.model.Incident
import org.stuvvion.management.incidents.domain.model.IncidentEvent

interface IncidentReader {
    suspend fun findById(id: UUID): Incident?
    suspend fun list(query: ListIncidentsQuery): List<Incident>
    suspend fun events(incidentId: UUID, limit: Int): List<IncidentEvent>
}
