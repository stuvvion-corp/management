package org.stuvvion.management.shared.adapter.cache.redis

import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.reactive.awaitFirstOrNull
import org.slf4j.LoggerFactory
import org.springframework.data.redis.core.ReactiveStringRedisTemplate
import org.stuvvion.management.shared.adapter.cache.CacheCodec
import org.stuvvion.management.shared.adapter.cache.ReactiveCache

class RedisReactiveCache<K : Any, V : Any>(
    private val redis: ReactiveStringRedisTemplate,
    namespace: String,
    private val ttl: Duration,
    private val keyOf: (K) -> String,
    private val codec: CacheCodec<V>,
    private val commandTimeout: Duration = Duration.ofMillis(250),
) : ReactiveCache<K, V> {

    private val log = LoggerFactory.getLogger(RedisReactiveCache::class.java)
    private val prefix = "mgmt:cache:$namespace:"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val inFlight = ConcurrentHashMap<String, Deferred<V?>>()

    override suspend fun getOrLoad(key: K, loader: suspend () -> V?): V? {
        val redisKey = prefix + keyOf(key)
        read(redisKey)?.let { return it }
        val load = inFlight.computeIfAbsent(redisKey) {
            scope.async {
                try {
                    loader()?.also { write(redisKey, it) }
                } finally {
                    inFlight.remove(redisKey)
                }
            }
        }
        return load.await()
    }

    override suspend fun invalidate(key: K) {
        val redisKey = prefix + keyOf(key)
        try {
            redis.delete(redisKey).timeout(commandTimeout).awaitFirstOrNull()
        } catch (e: Exception) {
            log.warn("redis cache invalidate failed key={} cause={}", redisKey, e.javaClass.simpleName)
        }
    }

    private suspend fun read(redisKey: String): V? {
        val raw = try {
            redis.opsForValue().get(redisKey).timeout(commandTimeout).awaitFirstOrNull()
        } catch (e: Exception) {
            log.warn("redis cache read failed key={} cause={}", redisKey, e.javaClass.simpleName)
            return null
        } ?: return null
        return try {
            codec.decode(raw)
        } catch (e: Exception) {
            log.warn("redis cache value discarded key={} cause={}", redisKey, e.javaClass.simpleName)
            try { redis.delete(redisKey).timeout(commandTimeout).awaitFirstOrNull() } catch (_: Exception) { }
            null
        }
    }

    private suspend fun write(redisKey: String, value: V) {
        try {
            redis.opsForValue().set(redisKey, codec.encode(value), ttl).timeout(commandTimeout).awaitFirstOrNull()
        } catch (e: Exception) {
            log.warn("redis cache write failed key={} cause={}", redisKey, e.javaClass.simpleName)
        }
    }
}