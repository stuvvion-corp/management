package org.stuvvion.management.shared.application.port.input

import java.time.Duration
import org.stuvvion.management.shared.application.result.RateLimitDecision

interface CheckRateLimit {
    suspend fun check(key: String, limit: Int, window: Duration): RateLimitDecision
}