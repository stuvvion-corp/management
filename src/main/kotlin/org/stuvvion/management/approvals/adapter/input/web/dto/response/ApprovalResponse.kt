package org.stuvvion.management.approvals.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID

data class ApprovalResponse(
    val id: UUID,
    val action: String,
    val targetType: String,
    val targetId: String,
    val organizationId: UUID?,
    val requestedBy: String,
    val reason: String,
    val status: String,
    val decidedBy: String?,
    val decidedAt: Instant?,
    val decisionNote: String?,
    val expiresAt: Instant,
    val createdAt: Instant,
    val version: Long,
)
