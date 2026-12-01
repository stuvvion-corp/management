package org.stuvvion.management.usage.adapter.output.cache

import org.stuvvion.management.shared.adapter.cache.ReactiveCache
import org.stuvvion.management.usage.application.port.output.MetricCatalog
import org.stuvvion.management.usage.domain.model.MetricDefinition

class CachingMetricCatalog(
    private val delegate: MetricCatalog,
    private val cache: ReactiveCache<String, Map<String, MetricDefinition>>,
) : MetricCatalog {
    override suspend fun all(): Map<String, MetricDefinition> = cache.getOrLoad("all") { delegate.all() } ?: emptyMap()
}