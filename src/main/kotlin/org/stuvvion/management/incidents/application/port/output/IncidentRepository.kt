package org.stuvvion.management.incidents.application.port.output

import java.util.UUID
import org.stuvvion.management.incidents.domain.model.Incident
import org.stuvvion.management.incidents.domain.model.IncidentEvent

interface IncidentRepository {
    /** false si ya existía un incidente abierto con la misma huella (no se duplica; no aborta la transacción). */
    suspend fun insert(incident: Incident): Boolean
    suspend fun findById(id: UUID): Incident?
    suspend fun findOpenByFingerprint(fingerprint: String): Incident?
    /** Control optimista: null si la versión cambió. */
    suspend fun update(incident: Incident, expectedVersion: Long): Incident?
    suspend fun appendEvent(event: IncidentEvent)
}
