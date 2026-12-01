package org.stuvvion.management.tenantauth.application.result

data class TenantTokens(val accessToken: String, val refreshToken: String, val expiresInSeconds: Long)
