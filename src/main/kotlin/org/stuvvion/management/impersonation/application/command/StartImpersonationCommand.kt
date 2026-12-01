package org.stuvvion.management.impersonation.application.command

import java.util.UUID

data class StartImpersonationCommand(
    val targetUserId: String,
    val organizationId: UUID,
    val appKey: String,
    val reason: String,
    val durationMinutes: Long?,
    val approvalId: UUID?,
    val deviceInfo: String?,
)
