package org.stuvvion.management.plans.application.port.input

import org.stuvvion.management.plans.application.command.CreatePlanCommand
import org.stuvvion.management.plans.domain.model.Plan
import org.stuvvion.management.shared.domain.model.Actor

interface CreatePlan {
    suspend fun create(command: CreatePlanCommand, actor: Actor, correlationId: String?): Plan
}