package org.stuvvion.management.impersonation.application.query

import java.time.Instant
import java.util.UUID

data class ImpersonationCursor(val startedAt: Instant, val id: UUID)
