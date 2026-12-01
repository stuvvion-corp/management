package org.stuvvion.management.incidents.domain.service

import org.stuvvion.management.incidents.domain.model.IncidentStatus
import org.stuvvion.management.incidents.domain.model.IncidentStatus.*

object IncidentWorkflow {
    private val ALLOWED: Map<IncidentStatus, Set<IncidentStatus>> = mapOf(
        OPEN to setOf(ACK, INVESTIGATING, MITIGATED, RESOLVED),
        ACK to setOf(INVESTIGATING, MITIGATED, RESOLVED),
        INVESTIGATING to setOf(MITIGATED, RESOLVED),
        MITIGATED to setOf(INVESTIGATING, RESOLVED),
        RESOLVED to setOf(CLOSED, INVESTIGATING), // reabrir = volver a INVESTIGATING
        CLOSED to emptySet(),
    )

    fun canTransition(from: IncidentStatus, to: IncidentStatus): Boolean = to in ALLOWED.getValue(from)
}
