package org.stuvvion.management.approvals.application.query

import org.stuvvion.management.approvals.domain.model.ApprovalStatus

data class ListApprovalsQuery(val status: ApprovalStatus?, val cursor: ApprovalCursor?, val limit: Int)
