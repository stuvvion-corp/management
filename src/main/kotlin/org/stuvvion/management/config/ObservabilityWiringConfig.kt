package org.stuvvion.management.config

import java.time.Clock
import java.time.Duration
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.r2dbc.core.DatabaseClient
import org.stuvvion.management.observability.adapter.input.scheduler.RequestLogScheduler
import org.stuvvion.management.observability.adapter.input.web.filter.RequestLogWebFilter
import org.stuvvion.management.observability.adapter.output.persistence.R2dbcBusinessHealthReader
import org.stuvvion.management.observability.adapter.output.persistence.R2dbcRequestLogStore
import org.stuvvion.management.observability.application.service.ObservabilityService
import org.stuvvion.management.observability.application.service.RequestLogBuffer
import org.stuvvion.management.shared.application.DistributedLock

@Configuration
class ObservabilityWiringConfig {
    @Bean fun requestLogBuffer(db: DatabaseClient) = RequestLogBuffer(R2dbcRequestLogStore(db))
    @Bean fun requestLogWebFilter(buffer: RequestLogBuffer, clock: Clock) = RequestLogWebFilter(buffer, clock)
    @Bean fun requestLogScheduler(buffer: RequestLogBuffer, lock: DistributedLock, clock: Clock, @Value("\${management.observability.retention:P60D}") retention: Duration) =
        RequestLogScheduler(buffer, lock, retention, clock)
    @Bean fun observabilityService(db: DatabaseClient, clock: Clock) = ObservabilityService(R2dbcRequestLogStore(db), R2dbcBusinessHealthReader(db), clock)
}
