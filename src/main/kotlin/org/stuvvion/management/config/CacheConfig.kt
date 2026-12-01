package org.stuvvion.management.config

import java.time.Duration
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.data.redis.core.ReactiveStringRedisTemplate
import org.stuvvion.management.shared.adapter.cache.CacheFactory
import org.stuvvion.management.shared.adapter.cache.CacheProvider

@Configuration
class CacheConfig {
    @Bean
    fun cacheFactory(
        @Value("\${management.cache.provider:caffeine}") provider: String,
        @Value("\${management.cache.redis.command-timeout:PT0.25S}") timeout: Duration,
        redis: ObjectProvider<ReactiveStringRedisTemplate>,
    ): CacheFactory = CacheFactory(CacheProvider.parse(provider), redis, timeout)
}