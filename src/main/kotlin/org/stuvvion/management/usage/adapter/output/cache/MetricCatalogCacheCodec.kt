package org.stuvvion.management.usage.adapter.output.cache

import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.stuvvion.management.shared.adapter.cache.CacheCodec
import org.stuvvion.management.shared.adapter.cache.JsonCodecSupport
import org.stuvvion.management.shared.adapter.cache.JsonCodecSupport.str
import org.stuvvion.management.shared.adapter.cache.JsonCodecSupport.strOrNull
import org.stuvvion.management.usage.domain.model.MetricDefinition

object MetricCatalogCacheCodec : CacheCodec<Map<String, MetricDefinition>> {
    override fun encode(value: Map<String, MetricDefinition>): String = JsonCodecSupport.envelope {
        put("items", buildJsonArray {
            value.values.forEach { m ->
                add(buildJsonObject { put("key", m.key); put("unit", m.unit); put("entitlementKey", m.entitlementKey) })
            }
        })
    }

    override fun decode(raw: String): Map<String, MetricDefinition> =
        JsonCodecSupport.open(raw).getValue("items").jsonArray
            .map { it.jsonObject }
            .associate { o ->
                val def = MetricDefinition(o.str("key"), o.str("unit"), o.strOrNull("entitlementKey"))
                def.key to def
            }
}