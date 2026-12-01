package org.stuvvion.management.adminauth.application.result

import java.util.UUID

data class AccountOverview(val id: UUID, val email: String, val displayName: String, val roles: Set<String>, val twoFactorEnabled: Boolean, val recoveryCodesRemaining: Int)
