package org.stuvvion.management.entitlements.adapter.output.access

import java.time.Clock
import java.time.Duration
import java.util.UUID
import org.stuvvion.management.entitlements.application.port.output.EffectiveEntitlementsReader
import org.stuvvion.management.entitlements.application.port.output.SubscriptionRepository
import org.stuvvion.management.entitlements.domain.model.EffectiveEntitlements
import org.stuvvion.management.entitlements.domain.model.EffectiveGrant
import org.stuvvion.management.plans.api.PlanCatalogApi

class ComputedEntitlementsReader(
    private val subscriptions: SubscriptionRepository,
    private val plans: PlanCatalogApi,
    private val clock: Clock,
    private val validity: Duration,
) : EffectiveEntitlementsReader {

    override suspend fun find(organizationId: UUID, appKey: String): EffectiveEntitlements? {
        val subscription = subscriptions.findLive(organizationId, appKey) ?: return null
        val plan = plans.snapshot(subscription.planVersionId) ?: return null
        val grants = plan.grants.map { EffectiveGrant(it.key, it.type, it.intValue, it.boolValue) }
        return EffectiveEntitlements.compute(subscription, plan.planKey, plan.versionNumber, grants, clock.instant(), validity)
    }

    override suspend fun evict(organizationId: UUID, appKey: String) = Unit
}