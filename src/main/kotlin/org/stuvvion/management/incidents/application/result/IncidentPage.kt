package org.stuvvion.management.incidents.application.result

import org.stuvvion.management.incidents.application.query.IncidentCursor
import org.stuvvion.management.incidents.domain.model.Incident

data class IncidentPage(val items: List<Incident>, val next: IncidentCursor?)
