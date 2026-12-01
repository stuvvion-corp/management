package org.stuvvion.management.shared.application.port.output

import java.time.Duration
import org.stuvvion.management.shared.application.result.RateLimitDecision

interface RateLimiter {
    suspend fun tryAcquire(key: String, limit: Int, window: Duration): RateLimitDecision
}