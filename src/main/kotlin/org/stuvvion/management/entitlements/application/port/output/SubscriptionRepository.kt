package org.stuvvion.management.entitlements.application.port.output

import java.util.UUID
import org.stuvvion.management.entitlements.application.query.SubscriptionCursor
import org.stuvvion.management.entitlements.domain.model.Subscription
import org.stuvvion.management.entitlements.domain.model.SubscriptionEvent

interface SubscriptionRepository {
    suspend fun findLive(organizationId: UUID, appKey: String): Subscription?

    suspend fun findById(organizationId: UUID, id: UUID): Subscription?

    suspend fun insert(subscription: Subscription): Subscription

    suspend fun update(subscription: Subscription, expectedVersion: Long): Subscription?

    suspend fun insertEvent(event: SubscriptionEvent)

    suspend fun list(organizationId: UUID, cursor: SubscriptionCursor?, limit: Int): List<Subscription>
}