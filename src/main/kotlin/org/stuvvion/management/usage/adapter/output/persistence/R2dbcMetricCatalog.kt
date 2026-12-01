package org.stuvvion.management.usage.adapter.output.persistence

import kotlinx.coroutines.flow.toList
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.usage.application.port.output.MetricCatalog
import org.stuvvion.management.usage.domain.model.MetricDefinition

class R2dbcMetricCatalog(private val db: DatabaseClient) : MetricCatalog {

    override suspend fun all(): Map<String, MetricDefinition> =
        db.sql(SELECT_ACTIVE_METRICS)
            .map { row, _ ->
                MetricDefinition(
                    key = row.get("key", String::class.java)!!,
                    unit = row.get("unit", String::class.java)!!,
                    entitlementKey = row.get("entitlement_key", String::class.java),
                )
            }
            .flow()
            .toList()
            .associateBy(MetricDefinition::key)

    private companion object {
        const val SELECT_ACTIVE_METRICS = """
            SELECT key, unit, entitlement_key
            FROM metering.metric
            WHERE status = 'ACTIVE'
            ORDER BY key
        """
    }
}