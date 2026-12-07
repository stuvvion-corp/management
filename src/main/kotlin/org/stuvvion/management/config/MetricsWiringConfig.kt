package org.stuvvion.management.config

import java.time.Clock
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.r2dbc.core.DatabaseClient
import org.stuvvion.management.metrics.adapter.output.persistence.R2dbcMetricsReader
import org.stuvvion.management.metrics.application.service.MetricsService

@Configuration
class MetricsWiringConfig {
    @Bean fun metricsService(db: DatabaseClient, clock: Clock) = MetricsService(R2dbcMetricsReader(db), clock)
}
