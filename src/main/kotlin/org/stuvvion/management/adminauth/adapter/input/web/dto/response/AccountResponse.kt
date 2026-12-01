package org.stuvvion.management.adminauth.adapter.input.web.dto.response

data class AccountResponse(val id: java.util.UUID, val email: String, val displayName: String, val roles: Set<String>, val twoFactorEnabled: Boolean, val recoveryCodesRemaining: Int)
