package org.stuvvion.management.shared.adapter.cache

import java.time.Duration
import org.springframework.beans.factory.ObjectProvider
import org.springframework.data.redis.core.ReactiveStringRedisTemplate
import org.stuvvion.management.shared.adapter.cache.caffeine.CaffeineReactiveCache
import org.stuvvion.management.shared.adapter.cache.redis.RedisReactiveCache

class CacheFactory(
    private val provider: CacheProvider,
    private val redis: ObjectProvider<ReactiveStringRedisTemplate>,
    private val redisCommandTimeout: Duration,
) {
    fun <K : Any, V : Any> create(
        name: String,
        ttl: Duration,
        maxSize: Long,
        keyOf: (K) -> String,
        codec: CacheCodec<V>,
    ): ReactiveCache<K, V> = when (provider) {
        CacheProvider.CAFFEINE -> CaffeineReactiveCache(ttl, maxSize)
        CacheProvider.REDIS -> RedisReactiveCache(
            redis = checkNotNull(redis.ifAvailable) { "management.cache.provider=redis requires spring-data-redis configuration (spring.data.redis.*)" },
            namespace = name,
            ttl = ttl,
            keyOf = keyOf,
            codec = codec,
            commandTimeout = redisCommandTimeout,
        )
    }
}