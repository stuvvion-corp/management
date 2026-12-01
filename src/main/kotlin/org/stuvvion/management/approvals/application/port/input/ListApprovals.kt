package org.stuvvion.management.approvals.application.port.input

import org.stuvvion.management.approvals.application.query.ListApprovalsQuery
import org.stuvvion.management.approvals.application.result.ApprovalPage

interface ListApprovals {
    suspend fun list(query: ListApprovalsQuery): ApprovalPage
}
