package org.stuvvion.management

import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.data.redis.connection.RedisStandaloneConfiguration
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory
import org.springframework.data.redis.core.ReactiveStringRedisTemplate
import org.stuvvion.management.shared.adapter.cache.CacheCodec
import org.stuvvion.management.shared.adapter.cache.redis.RedisReactiveCache
import org.stuvvion.management.shared.adapter.output.ratelimit.RedisRateLimiter
import org.testcontainers.containers.GenericContainer
import org.testcontainers.utility.DockerImageName

/** Requiere Docker: ./gradlew integrationTest */
@Tag("integration")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RedisIntegrationTest {
    private class StringCodec : CacheCodec<String> {
        override fun encode(value: String) = value
        override fun decode(raw: String) = if (raw == "corrupt") error("bad") else raw
    }

    private val redis = GenericContainer(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379)
    private lateinit var factory: LettuceConnectionFactory
    private lateinit var template: ReactiveStringRedisTemplate

    @BeforeAll
    fun start() {
        redis.start()
        factory = LettuceConnectionFactory(RedisStandaloneConfiguration(redis.host, redis.getMappedPort(6379))).also { it.afterPropertiesSet() }
        template = ReactiveStringRedisTemplate(factory)
    }

    @AfterAll
    fun stop() { factory.destroy(); redis.stop() }

    private fun cache() = RedisReactiveCache<String, String>(template, "t", Duration.ofSeconds(30), { it }, StringCodec())

    @Test
    fun `caches, does not cache absence, invalidates`() = runTest {
        val c = cache(); var loads = 0
        assertEquals("v", c.getOrLoad("a") { loads++; "v" })
        assertEquals("v", c.getOrLoad("a") { loads++; "other" })
        assertEquals(1, loads)
        assertNull(c.getOrLoad("missing") { null })
        c.invalidate("a")
        assertEquals("fresh", c.getOrLoad("a") { "fresh" })
    }

    @Test
    fun `corrupt value is discarded and reloaded`() = runTest {
        template.opsForValue().set("mgmt:cache:t:bad", "corrupt").block()
        assertEquals("ok", cache().getOrLoad("bad") { "ok" })
    }

    @Test
    fun `rate limiter counts across calls`() = runTest {
        val l = RedisRateLimiter(template)
        repeat(2) { assertTrue(l.tryAcquire("k1", 2, Duration.ofMinutes(1)).allowed) }
        assertFalse(l.tryAcquire("k1", 2, Duration.ofMinutes(1)).allowed)
    }

    @Test
    fun `fails open when redis is unreachable`() = runTest {
        val dead = LettuceConnectionFactory(RedisStandaloneConfiguration("127.0.0.1", 1)).also { it.afterPropertiesSet() }
        val t = ReactiveStringRedisTemplate(dead)
        assertEquals("db", RedisReactiveCache<String, String>(t, "t", Duration.ofSeconds(5), { it }, StringCodec(), Duration.ofMillis(100)).getOrLoad("x") { "db" })
        assertTrue(RedisRateLimiter(t, Duration.ofMillis(100)).tryAcquire("x", 1, Duration.ofMinutes(1)).allowed)
        dead.destroy()
    }
}
