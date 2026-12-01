package org.stuvvion.management.privacy.application.port.input

import java.util.UUID
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.privacy.application.command.RegisterBreachCommand
import org.stuvvion.management.privacy.application.command.UpdateBreachCommand
import org.stuvvion.management.privacy.domain.model.BreachIncident

interface ManageBreaches {
    suspend fun register(actor: Actor, command: RegisterBreachCommand, correlationId: String?): BreachIncident
    suspend fun update(actor: Actor, id: UUID, command: UpdateBreachCommand, correlationId: String?): BreachIncident
    suspend fun list(limit: Int): List<BreachIncident>
}
