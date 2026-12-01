package org.stuvvion.management.adminauth.application.command

import java.util.UUID

data class ResetAdminMfaCommand(val targetId: UUID, val reason: String, val approvalId: UUID?)
