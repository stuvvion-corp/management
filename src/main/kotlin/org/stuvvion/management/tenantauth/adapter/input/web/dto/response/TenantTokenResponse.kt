package org.stuvvion.management.tenantauth.adapter.input.web.dto.response

data class TenantTokenResponse(val accessToken: String, val refreshToken: String, val tokenType: String = "Bearer", val expiresInSeconds: Long)
