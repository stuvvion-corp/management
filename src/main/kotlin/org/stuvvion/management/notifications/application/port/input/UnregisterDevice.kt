package org.stuvvion.management.notifications.application.port.input

import java.util.UUID
import org.stuvvion.management.shared.domain.model.Actor

interface UnregisterDevice {
    /** Solo el dueño puede borrar su dispositivo; uno ajeno responde NotFound. */
    suspend fun unregister(id: UUID, actor: Actor, correlationId: String?)
}
