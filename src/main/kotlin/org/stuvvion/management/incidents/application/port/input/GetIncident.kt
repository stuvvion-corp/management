package org.stuvvion.management.incidents.application.port.input

import java.util.UUID
import org.stuvvion.management.incidents.application.result.IncidentDetail

interface GetIncident {
    suspend fun get(id: UUID): IncidentDetail
}
