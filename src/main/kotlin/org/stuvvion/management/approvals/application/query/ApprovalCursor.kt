package org.stuvvion.management.approvals.application.query

import java.time.Instant
import java.util.UUID

data class ApprovalCursor(val createdAt: Instant, val id: UUID)
