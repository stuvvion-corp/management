package org.stuvvion.management.approvals.adapter.input.web.dto.response

data class ApprovalPageResponse(val items: List<ApprovalResponse>, val nextCursor: String?)
