package org.stuvvion.management.approvals.application.command

import java.util.UUID

data class RequestApprovalCommand(
    val action: String,
    val targetType: String,
    val targetId: String,
    val organizationId: UUID?,
    val reason: String,
    val ttlMinutes: Long?,
    val selfApprove: Boolean = false,
)
