package org.stuvvion.management.impersonation.application.port.input

import org.stuvvion.management.impersonation.application.command.StartImpersonationCommand
import org.stuvvion.management.impersonation.application.result.StartedImpersonation
import org.stuvvion.management.shared.domain.model.Actor

interface StartImpersonation {
    suspend fun start(command: StartImpersonationCommand, actor: Actor, correlationId: String?): StartedImpersonation
}
