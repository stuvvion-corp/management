package org.stuvvion.management.approvals.application.port.output

import java.util.UUID
import org.stuvvion.management.approvals.application.query.ListApprovalsQuery
import org.stuvvion.management.approvals.domain.model.ApprovalRequest

interface ApprovalReader {
    suspend fun findById(id: UUID): ApprovalRequest?
    suspend fun list(query: ListApprovalsQuery): List<ApprovalRequest>
}
