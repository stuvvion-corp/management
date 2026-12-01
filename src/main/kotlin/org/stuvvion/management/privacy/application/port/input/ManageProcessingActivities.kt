package org.stuvvion.management.privacy.application.port.input

import java.util.UUID
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.privacy.application.command.SaveProcessingActivityCommand
import org.stuvvion.management.privacy.domain.model.ProcessingActivity

interface ManageProcessingActivities {
    suspend fun create(actor: Actor, command: SaveProcessingActivityCommand, correlationId: String?): ProcessingActivity
    suspend fun update(actor: Actor, id: UUID, command: SaveProcessingActivityCommand, correlationId: String?): ProcessingActivity
    suspend fun list(onlyActive: Boolean): List<ProcessingActivity>
}
