package org.stuvvion.management.incidents.application.query

import org.stuvvion.management.incidents.domain.model.IncidentStatus

data class ListIncidentsQuery(val status: IncidentStatus?, val assignedTo: String?, val cursor: IncidentCursor?, val limit: Int)
