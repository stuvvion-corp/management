package org.stuvvion.management.shared.adapter.output.ratelimit

import java.time.Duration
import kotlinx.coroutines.reactive.awaitFirstOrNull
import org.slf4j.LoggerFactory
import org.springframework.data.redis.core.ReactiveStringRedisTemplate
import org.springframework.data.redis.core.script.RedisScript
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
            val count = redis.execute(INCREMENT, listOf(redisKey), listOf(window.toMillis().toString()))
                .next().timeout(commandTimeout).awaitFirstOrNull() ?: 1L
            val ttl = if (count > limit) redis.getExpire(redisKey).timeout(commandTimeout).awaitFirstOrNull()?.seconds ?: window.seconds else 0L
            RateLimitDecision(count <= limit, (limit - count).toInt().coerceAtLeast(0), ttl.coerceAtLeast(1))
        } catch (e: Exception) {
            log.warn("redis rate limiter unavailable, allowing request cause={}", e.javaClass.simpleName)
            RateLimitDecision(true, limit, 0)
        }

    private companion object {
        // Contar y fijar la caducidad en una sola operación: un contador sin TTL bloquearía la clave para siempre.
        // También repara las claves que ya quedaron sin caducidad.
        val INCREMENT: RedisScript<Long> = RedisScript.of(
            """
            local count = redis.call('INCR', KEYS[1])
            if redis.call('PTTL', KEYS[1]) < 0 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end
            return count
            """.trimIndent(),
            Long::class.javaObjectType,
        )
    }
}