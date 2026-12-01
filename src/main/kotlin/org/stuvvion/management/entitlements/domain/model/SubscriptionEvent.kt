package org.stuvvion.management.entitlements.domain.model

import java.time.Instant
import java.util.UUID

data class SubscriptionEvent(
    val id: UUID,
    val subscriptionId: UUID,
    val organizationId: UUID,
    val appKey: String,
    val occurredAt: Instant,
    val actorId: String,
    val type: SubscriptionEventType,
    val fromStatus: SubscriptionStatus?,
    val toStatus: SubscriptionStatus,
    val fromPlanVersionId: UUID?,
    val toPlanVersionId: UUID,
    val reason: String?,
    val correlationId: String?,
) {
    companion object {
        fun of(
            id: UUID,
            before: Subscription?,
            transition: Transition,
            actorId: String,
            correlationId: String?,
            now: Instant,
        ): SubscriptionEvent {
            val after = transition.subscription
            return SubscriptionEvent(
                id = id, subscriptionId = after.id, organizationId = after.organizationId, appKey = after.appKey,
                occurredAt = now, actorId = actorId, type = transition.type,
                fromStatus = before?.status, toStatus = after.status,
                fromPlanVersionId = before?.planVersionId,
                toPlanVersionId = if (transition.type == SubscriptionEventType.PLAN_CHANGE_SCHEDULED) {
                    after.pendingPlanVersionId!!
                } else {
                    after.planVersionId
                },
                reason = transition.reason, correlationId = correlationId,
            )
        }
    }
}