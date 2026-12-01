package org.stuvvion.management.approvals.domain.model

import java.time.Duration

object ApprovalRules {
    const val MIN_REASON = 10
    const val MAX_REASON = 500
    val DEFAULT_TTL: Duration = Duration.ofMinutes(60)
    val MAX_TTL: Duration = Duration.ofHours(24)
}
