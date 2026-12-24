package org.stuvvion.management.entitlements.application.port.input

import java.util.UUID
import org.stuvvion.management.entitlements.domain.model.PeriodUnit
import org.stuvvion.management.entitlements.domain.model.Subscription
import org.stuvvion.management.shared.domain.model.Actor

interface ReactivateSubscription {
    suspend fun reactivate(organizationId: UUID, subscriptionId: UUID, expectedVersion: Long, actor: Actor, correlationId: String?): Subscription
    /** Pasa al período siguiente. */
    suspend fun renew(organizationId: UUID, subscriptionId: UUID, unit: PeriodUnit, expectedVersion: Long, actor: Actor, correlationId: String?): Subscription
    suspend fun activate(organizationId: UUID, subscriptionId: UUID, expectedVersion: Long, actor: Actor, correlationId: String?): Subscription
}
