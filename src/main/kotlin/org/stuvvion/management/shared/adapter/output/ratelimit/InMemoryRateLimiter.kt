package org.stuvvion.management.shared.adapter.output.ratelimit

import java.time.Clock
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import org.stuvvion.management.shared.application.port.output.RateLimiter
import org.stuvvion.management.shared.application.result.RateLimitDecision

class InMemoryRateLimiter(private val clock: Clock = Clock.systemUTC()) : RateLimiter {
    private class Window(val endsAtMillis: Long, var count: Int)

    private val windows = ConcurrentHashMap<String, Window>()

    override suspend fun tryAcquire(key: String, limit: Int, window: Duration): RateLimitDecision {
        val now = clock.millis()
        if (windows.size > MAX_KEYS) windows.entries.removeIf { it.value.endsAtMillis <= now }
        val w = windows.compute(key) { _, cur ->
            if (cur == null || cur.endsAtMillis <= now) Window(now + window.toMillis(), 1)
            else cur.also { it.count++ }
        }!!
        val allowed = w.count <= limit
        return RateLimitDecision(allowed, (limit - w.count).coerceAtLeast(0), ((w.endsAtMillis - now) / 1000).coerceAtLeast(1))
    }

    private companion object {
        const val MAX_KEYS = 50_000
    }
}