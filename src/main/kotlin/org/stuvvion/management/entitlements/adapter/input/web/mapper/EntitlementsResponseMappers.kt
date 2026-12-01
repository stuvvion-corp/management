package org.stuvvion.management.entitlements.adapter.input.web.mapper

import org.stuvvion.management.entitlements.adapter.input.web.dto.response.EntitlementGrantResponse
import org.stuvvion.management.entitlements.adapter.input.web.dto.response.EntitlementsResponse
import org.stuvvion.management.entitlements.adapter.input.web.dto.response.SubscriptionResponse
import org.stuvvion.management.entitlements.domain.model.EffectiveEntitlements
import org.stuvvion.management.entitlements.domain.model.Subscription

internal fun Subscription.toResponse() = SubscriptionResponse(
    id, organizationId, appKey, planVersionId, status.name, periodStart, periodEnd, trialEnd,
    cancelAtPeriodEnd, pendingPlanVersionId, createdAt, updatedAt, version,
)

internal fun EffectiveEntitlements.toResponse() = EntitlementsResponse(
    organizationId, appKey, planKey, planVersionNumber, status.name, periodEnd, trialEnd, cancelAtPeriodEnd,
    grants.map { EntitlementGrantResponse(it.key, it.type, it.intValue, it.boolValue) }, version, computedAt, validUntil,
)
