package org.stuvvion.management.organizations.application.query

import java.time.Instant
import java.util.UUID

data class OrganizationCursor(
    val createdAt: Instant,
    val id: UUID
)