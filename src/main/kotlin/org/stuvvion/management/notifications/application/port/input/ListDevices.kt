package org.stuvvion.management.notifications.application.port.input

import org.stuvvion.management.notifications.domain.model.PushDevice
import org.stuvvion.management.shared.domain.model.Actor

interface ListDevices {
    suspend fun list(actor: Actor): List<PushDevice>
}
