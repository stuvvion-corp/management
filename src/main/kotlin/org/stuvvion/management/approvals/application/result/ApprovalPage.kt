package org.stuvvion.management.approvals.application.result

import org.stuvvion.management.approvals.application.query.ApprovalCursor
import org.stuvvion.management.approvals.domain.model.ApprovalRequest

data class ApprovalPage(val items: List<ApprovalRequest>, val next: ApprovalCursor?)
