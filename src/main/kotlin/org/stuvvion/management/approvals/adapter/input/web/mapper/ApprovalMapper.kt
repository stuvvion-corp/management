package org.stuvvion.management.approvals.adapter.input.web.mapper

import org.stuvvion.management.approvals.adapter.input.web.dto.response.ApprovalResponse
import org.stuvvion.management.approvals.domain.model.ApprovalRequest

fun ApprovalRequest.toResponse() = ApprovalResponse(
    id, action, targetType, targetId, organizationId, requestedBy, reason, status.name, decidedBy, decidedAt, decisionNote,
    expiresAt, createdAt, version,
)
