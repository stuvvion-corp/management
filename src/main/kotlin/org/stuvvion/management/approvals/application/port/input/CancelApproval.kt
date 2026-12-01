package org.stuvvion.management.approvals.application.port.input

import java.util.UUID
import org.stuvvion.management.approvals.domain.model.ApprovalRequest
import org.stuvvion.management.shared.domain.model.Actor

interface CancelApproval {
    suspend fun cancel(id: UUID, actor: Actor, correlationId: String?): ApprovalRequest
}
