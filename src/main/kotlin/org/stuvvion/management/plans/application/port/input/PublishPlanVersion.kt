package org.stuvvion.management.plans.application.port.input

import java.util.UUID
import org.stuvvion.management.plans.domain.model.PlanVersion
import org.stuvvion.management.shared.domain.model.Actor

interface PublishPlanVersion {
    suspend fun publish(planId: UUID, versionId: UUID, expectedVersion: Long, actor: Actor, correlationId: String?, selfApprove: Boolean = false): PlanVersion
}