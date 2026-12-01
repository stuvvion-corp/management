package org.stuvvion.management.adminauth.application.result

data class IssuedTokens(val accessToken: String, val refreshToken: String, val expiresInSeconds: Long)
