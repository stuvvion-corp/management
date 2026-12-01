package org.stuvvion.management.privacy.application.port.input

import java.util.UUID
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.privacy.application.command.RegisterSubjectRequestCommand
import org.stuvvion.management.privacy.application.command.TransitionSubjectRequestCommand
import org.stuvvion.management.privacy.domain.model.DataSubjectRequest
import org.stuvvion.management.privacy.domain.model.RequestStatus

interface ManageDataSubjectRequests {
    suspend fun register(actor: Actor, command: RegisterSubjectRequestCommand, correlationId: String?): DataSubjectRequest
    suspend fun transition(actor: Actor, id: UUID, command: TransitionSubjectRequestCommand, correlationId: String?): DataSubjectRequest
    suspend fun list(status: RequestStatus?, overdueOnly: Boolean, limit: Int): List<DataSubjectRequest>
}
