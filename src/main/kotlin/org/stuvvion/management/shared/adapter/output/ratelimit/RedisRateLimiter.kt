package org.stuvvion.management.shared.adapter.output.ratelimit

import java.time.Duration
import kotlinx.coroutines.reactive.awaitFirstOrNull
import org.slf4j.LoggerFactory
import org.springframework.data.redis.core.ReactiveStringRedisTemplate
import org.stuvvion.management.shared.application.port.output.RateLimiter
import org.stuvvion.management.shared.application.result.RateLimitDecision

class RedisRateLimiter(
    private val redis: ReactiveStringRedisTemplate,
    private val commandTimeout: Duration = Duration.ofMillis(150),
) : RateLimiter {
    private val log = LoggerFactory.getLogger(RedisRateLimiter::class.java)

    override suspend fun tryAcquire(key: String, limit: Int, window: Duration): RateLimitDecision =
        try {
            val redisKey = "mgmt:rl:$key"
            val count = redis.opsForValue().increment(redisKey).timeout(commandTimeout).awaitFirstOrNull() ?: 1L
            if (count == 1L) redis.expire(redisKey, window).timeout(commandTimeout).awaitFirstOrNull()
            val ttl = if (count > limit) redis.getExpire(redisKey).timeout(commandTimeout).awaitFirstOrNull()?.seconds ?: window.seconds else 0L
            RateLimitDecision(count <= limit, (limit - count).toInt().coerceAtLeast(0), ttl.coerceAtLeast(1))
        } catch (e: Exception) {
            log.warn("redis rate limiter unavailable, allowing request cause={}", e.javaClass.simpleName)
            RateLimitDecision(true, limit, 0)
        }
}