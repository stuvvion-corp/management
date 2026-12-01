package org.stuvvion.management.incidents.application.port.input

import org.stuvvion.management.incidents.application.query.ListIncidentsQuery
import org.stuvvion.management.incidents.application.result.IncidentPage

interface ListIncidents {
    suspend fun list(query: ListIncidentsQuery): IncidentPage
}
