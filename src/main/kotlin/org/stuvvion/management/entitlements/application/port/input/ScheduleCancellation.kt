package org.stuvvion.management.entitlements.application.port.input

import java.util.UUID
import org.stuvvion.management.entitlements.domain.model.Subscription
import org.stuvvion.management.shared.domain.model.Actor

interface ScheduleCancellation {
    suspend fun scheduleCancellation(organizationId: UUID, subscriptionId: UUID, expectedVersion: Long, actor: Actor, correlationId: String?): Subscription
}