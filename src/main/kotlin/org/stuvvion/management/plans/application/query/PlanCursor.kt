package org.stuvvion.management.plans.application.query

import java.time.Instant
import java.util.UUID

data class PlanCursor(
    val createdAt: Instant,
    val id: UUID
)