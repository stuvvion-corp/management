package org.stuvvion.management.privacy.application.port.output

import java.util.UUID
import org.stuvvion.management.privacy.domain.model.BreachIncident

interface BreachIncidentRepository {
    suspend fun insert(item: BreachIncident)
    suspend fun findById(id: UUID): BreachIncident?
    suspend fun update(item: BreachIncident)
    suspend fun list(limit: Int): List<BreachIncident>
}
