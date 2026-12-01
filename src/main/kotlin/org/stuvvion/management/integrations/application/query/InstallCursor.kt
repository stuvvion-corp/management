package org.stuvvion.management.integrations.application.query

import java.time.Instant
import java.util.UUID

data class InstallCursor(val createdAt: Instant, val id: UUID)
