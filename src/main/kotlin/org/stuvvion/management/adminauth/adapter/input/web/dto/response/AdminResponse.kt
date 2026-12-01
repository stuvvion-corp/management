package org.stuvvion.management.adminauth.adapter.input.web.dto.response

data class AdminResponse(val id: java.util.UUID, val email: String, val displayName: String, val roles: Set<String>, val enabled: Boolean, val twoFactorEnabled: Boolean, val lastLoginAt: java.time.Instant?, val createdAt: java.time.Instant)
