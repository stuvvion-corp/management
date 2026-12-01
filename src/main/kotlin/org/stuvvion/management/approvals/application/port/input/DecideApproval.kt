package org.stuvvion.management.approvals.application.port.input

import java.util.UUID
import org.stuvvion.management.approvals.domain.model.ApprovalRequest
import org.stuvvion.management.shared.domain.model.Actor

interface DecideApproval {
    suspend fun decide(id: UUID, approve: Boolean, note: String?, expectedVersion: Long, actor: Actor, correlationId: String?): ApprovalRequest
}
