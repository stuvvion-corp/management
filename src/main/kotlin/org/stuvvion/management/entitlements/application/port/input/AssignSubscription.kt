package org.stuvvion.management.entitlements.application.port.input

import java.util.UUID
import org.stuvvion.management.entitlements.application.command.AssignSubscriptionCommand
import org.stuvvion.management.entitlements.domain.model.Subscription
import org.stuvvion.management.shared.domain.model.Actor

interface AssignSubscription {
    suspend fun assign(organizationId: UUID, command: AssignSubscriptionCommand, actor: Actor, correlationId: String?): Subscription
}