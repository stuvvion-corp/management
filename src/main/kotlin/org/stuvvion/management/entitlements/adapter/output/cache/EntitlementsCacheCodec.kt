package org.stuvvion.management.entitlements.adapter.output.cache

import java.time.Instant
import java.util.UUID
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import org.stuvvion.management.entitlements.domain.model.EffectiveEntitlements
import org.stuvvion.management.entitlements.domain.model.EffectiveGrant
import org.stuvvion.management.entitlements.domain.model.SubscriptionStatus
import org.stuvvion.management.shared.adapter.cache.CacheCodec
import org.stuvvion.management.shared.adapter.cache.JsonCodecSupport
import org.stuvvion.management.shared.adapter.cache.JsonCodecSupport.str
import org.stuvvion.management.shared.adapter.cache.JsonCodecSupport.strOrNull

object EntitlementsCacheCodec : CacheCodec<EffectiveEntitlements> {
    override fun encode(value: EffectiveEntitlements): String = JsonCodecSupport.envelope {
        put("organizationId", value.organizationId.toString())
        put("appKey", value.appKey)
        put("subscriptionId", value.subscriptionId.toString())
        put("planVersionId", value.planVersionId.toString())
        put("planKey", value.planKey)
        put("planVersionNumber", value.planVersionNumber)
        put("status", value.status.name)
        put("periodEnd", value.periodEnd?.toString())
        put("trialEnd", value.trialEnd?.toString())
        put("cancelAtPeriodEnd", value.cancelAtPeriodEnd)
        put("version", value.version)
        put("computedAt", value.computedAt.toString())
        put("validUntil", value.validUntil.toString())
        put("grants", buildJsonArray {
            value.grants.forEach { g ->
                add(buildJsonObject {
                    put("key", g.key); put("type", g.type); put("int", g.intValue); put("bool", g.boolValue)
                })
            }
        })
    }

    override fun decode(raw: String): EffectiveEntitlements {
        val o = JsonCodecSupport.open(raw)
        return EffectiveEntitlements(
            organizationId = UUID.fromString(o.str("organizationId")),
            appKey = o.str("appKey"),
            subscriptionId = UUID.fromString(o.str("subscriptionId")),
            planVersionId = UUID.fromString(o.str("planVersionId")),
            planKey = o.str("planKey"),
            planVersionNumber = o.getValue("planVersionNumber").jsonPrimitive.int,
            status = SubscriptionStatus.valueOf(o.str("status")),
            periodEnd = o.strOrNull("periodEnd")?.let(Instant::parse),
            trialEnd = o.strOrNull("trialEnd")?.let(Instant::parse),
            cancelAtPeriodEnd = o.getValue("cancelAtPeriodEnd").jsonPrimitive.boolean,
            grants = o.getValue("grants").jsonArray.map {
                val g = it.jsonObject
                EffectiveGrant(
                    key = g.str("key"), type = g.str("type"),
                    intValue = (g["int"] as? JsonPrimitive)?.takeIf { p -> p !is JsonNull }?.long,
                    boolValue = (g["bool"] as? JsonPrimitive)?.takeIf { p -> p !is JsonNull }?.boolean,
                )
            },
            version = o.str("version"),
            computedAt = Instant.parse(o.str("computedAt")),
            validUntil = Instant.parse(o.str("validUntil")),
        )
    }
}
