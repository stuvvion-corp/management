package org.stuvvion.management.incidents.domain.model

import java.time.Instant
import java.util.UUID

data class IncidentEvent(
    val id: UUID,
    val incidentId: UUID,
    val type: IncidentEventType,
    val author: String,
    val body: String?,
    val fromStatus: IncidentStatus?,
    val toStatus: IncidentStatus?,
    val createdAt: Instant,
)
