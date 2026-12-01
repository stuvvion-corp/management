package org.stuvvion.management.plans.application.port.input

import java.util.UUID
import org.stuvvion.management.plans.application.command.VersionContentCommand
import org.stuvvion.management.plans.domain.model.PlanVersion
import org.stuvvion.management.shared.domain.model.Actor

interface UpdateDraftVersion {
    suspend fun update(
        planId: UUID,
        versionId: UUID,
        content: VersionContentCommand,
        expectedVersion: Long,
        actor: Actor,
        correlationId: String?,
    ): PlanVersion
}