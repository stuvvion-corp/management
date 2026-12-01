package org.stuvvion.management.config

import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.data.redis.core.ReactiveStringRedisTemplate
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.scheduling.annotation.EnableScheduling
import org.stuvvion.management.audit.adapter.input.scheduler.AuditPartitionScheduler
import org.stuvvion.management.audit.adapter.output.persistence.R2dbcAuditPartitionStore
import org.stuvvion.management.audit.application.port.input.MaintainAuditPartitions
import org.stuvvion.management.audit.application.service.AuditPartitionService
import org.stuvvion.management.shared.adapter.cache.CacheProvider
import org.stuvvion.management.shared.adapter.input.web.RateLimitWebFilter
import org.stuvvion.management.shared.adapter.output.ratelimit.InMemoryRateLimiter
import org.stuvvion.management.shared.adapter.output.ratelimit.RedisRateLimiter
import org.stuvvion.management.shared.application.port.input.CheckRateLimit
import org.stuvvion.management.shared.adapter.output.lock.R2dbcDistributedLock
import org.stuvvion.management.shared.application.DistributedLock
import org.stuvvion.management.shared.application.port.output.RateLimiter
import org.stuvvion.management.shared.application.service.RateLimitService

@Configuration
@EnableScheduling
class OperationsConfig {

    @Bean
    fun maintainAuditPartitions(db: DatabaseClient): MaintainAuditPartitions = AuditPartitionService(R2dbcAuditPartitionStore(db))

    @Bean
    @ConditionalOnProperty(name = ["management.audit.partitions.enabled"], havingValue = "true", matchIfMissing = true)
    fun auditPartitionScheduler(
        useCase: MaintainAuditPartitions,
        @Value("\${management.audit.partitions.months-ahead:6}") monthsAhead: Int,
    ) = AuditPartitionScheduler(useCase, monthsAhead)

    @Bean
    fun distributedLock(db: DatabaseClient): DistributedLock = R2dbcDistributedLock(db)

    @Bean
    fun rateLimiter(
        @Value("\${management.cache.provider:caffeine}") provider: String,
        redis: ObjectProvider<ReactiveStringRedisTemplate>,
    ): RateLimiter = when (CacheProvider.parse(provider)) {
        CacheProvider.REDIS -> RedisRateLimiter(checkNotNull(redis.ifAvailable) { "Redis is required when management.cache.provider=redis" })
        CacheProvider.CAFFEINE -> InMemoryRateLimiter()
    }

    @Bean
    fun checkRateLimit(limiter: RateLimiter): CheckRateLimit = RateLimitService(limiter)

    @Bean
    @ConditionalOnProperty(name = ["management.ratelimit.enabled"], havingValue = "true", matchIfMissing = true)
    fun rateLimitWebFilter(
        useCase: CheckRateLimit,
        @Value("\${management.ratelimit.read-per-minute:600}") read: Int,
        @Value("\${management.ratelimit.ingest-per-minute:3000}") ingest: Int,
        @Value("\${management.ratelimit.write-per-minute:120}") write: Int,
    ) = RateLimitWebFilter(useCase, read, ingest, write)
}