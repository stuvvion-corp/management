package org.stuvvion.management.approvals.application.port.input

import java.util.UUID
import org.stuvvion.management.approvals.domain.model.ApprovalRequest

interface GetApproval {
    suspend fun get(id: UUID): ApprovalRequest
}
