package org.stuvvion.management.adminauth.adapter.input.web.dto.response

data class AuthSessionResponse(val id: java.util.UUID, val ip: String?, val userAgent: String?, val createdAt: java.time.Instant, val lastUsedAt: java.time.Instant, val current: Boolean)
