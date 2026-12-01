package org.stuvvion.management.entitlements.application.port.input

import java.util.UUID
import org.stuvvion.management.entitlements.application.command.ChangePlanCommand
import org.stuvvion.management.entitlements.domain.model.Subscription
import org.stuvvion.management.shared.domain.model.Actor

interface ChangeSubscriptionPlan {
    suspend fun change(organizationId: UUID, subscriptionId: UUID, command: ChangePlanCommand, actor: Actor, correlationId: String?): Subscription
}