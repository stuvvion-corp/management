package org.stuvvion.management.incidents.application.query

import java.time.Instant
import java.util.UUID

data class IncidentCursor(val createdAt: Instant, val id: UUID)
