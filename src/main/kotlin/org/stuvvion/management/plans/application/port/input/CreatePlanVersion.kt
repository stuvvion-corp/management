package org.stuvvion.management.plans.application.port.input

import java.util.UUID
import org.stuvvion.management.plans.application.command.VersionContentCommand
import org.stuvvion.management.plans.domain.model.PlanVersion
import org.stuvvion.management.shared.domain.model.Actor

interface CreatePlanVersion {
    suspend fun create(planId: UUID, content: VersionContentCommand, actor: Actor, correlationId: String?): PlanVersion
}