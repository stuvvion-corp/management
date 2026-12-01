package org.stuvvion.management.shared.application.service

import java.time.Duration
import org.stuvvion.management.shared.application.port.input.CheckRateLimit
import org.stuvvion.management.shared.application.port.output.RateLimiter
import org.stuvvion.management.shared.application.result.RateLimitDecision

class RateLimitService(private val limiter: RateLimiter) : CheckRateLimit {
    override suspend fun check(key: String, limit: Int, window: Duration): RateLimitDecision {
        require(limit > 0 && !window.isZero && !window.isNegative) { "limit and window must be positive" }
        return limiter.tryAcquire(key, limit, window)
    }
}