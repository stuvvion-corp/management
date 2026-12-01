package org.stuvvion.management.usage.application.port.output

import org.stuvvion.management.usage.domain.model.MetricDefinition

interface MetricCatalog {
    suspend fun all(): Map<String, MetricDefinition>
}