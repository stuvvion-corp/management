package org.stuvvion.management.notifications.application.port.input

import org.stuvvion.management.notifications.application.command.RegisterDeviceCommand
import org.stuvvion.management.notifications.domain.model.PushDevice
import org.stuvvion.management.shared.domain.model.Actor

interface RegisterDevice {
    suspend fun register(command: RegisterDeviceCommand, actor: Actor, correlationId: String?): PushDevice
}
