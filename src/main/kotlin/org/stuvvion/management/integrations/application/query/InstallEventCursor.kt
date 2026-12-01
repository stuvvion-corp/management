package org.stuvvion.management.integrations.application.query

import java.time.Instant
import java.util.UUID

data class InstallEventCursor(val createdAt: Instant, val id: UUID)
