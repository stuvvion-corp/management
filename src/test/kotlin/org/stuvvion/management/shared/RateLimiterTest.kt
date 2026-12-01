package org.stuvvion.management.shared

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.stuvvion.management.shared.adapter.output.ratelimit.InMemoryRateLimiter
import org.stuvvion.management.shared.application.service.RateLimitService
import java.time.ZoneId

class RateLimiterTest {
    private class MutableClock(var now: Instant) : Clock() {
        override fun getZone() = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?) = this
        override fun instant(): Instant = now
    }

    @Test
    fun `allows up to the limit then rejects until the window rolls`() = runTest {
        val clock = MutableClock(Instant.parse("2026-01-01T00:00:00Z"))
        val service = RateLimitService(InMemoryRateLimiter(clock))
        val w = Duration.ofMinutes(1)
        repeat(3) { assertTrue(service.check("k", 3, w).allowed) }
        val denied = service.check("k", 3, w)
        assertFalse(denied.allowed)
        assertTrue(denied.retryAfterSeconds in 1..60)
        clock.now = clock.now.plusSeconds(61)
        assertTrue(service.check("k", 3, w).allowed)
    }

    @Test
    fun `keys are independent`() = runTest {
        val service = RateLimitService(InMemoryRateLimiter())
        assertTrue(service.check("a", 1, Duration.ofMinutes(1)).allowed)
        assertTrue(service.check("b", 1, Duration.ofMinutes(1)).allowed)
        assertFalse(service.check("a", 1, Duration.ofMinutes(1)).allowed)
    }
}