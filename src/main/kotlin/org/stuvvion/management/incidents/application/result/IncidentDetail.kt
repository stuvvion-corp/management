package org.stuvvion.management.incidents.application.result

import org.stuvvion.management.incidents.domain.model.Incident
import org.stuvvion.management.incidents.domain.model.IncidentEvent

data class IncidentDetail(val incident: Incident, val events: List<IncidentEvent>)
