package org.stuvvion.management.adminauth.adapter.input.web.dto.response

data class TokenResponse(val accessToken: String, val refreshToken: String, val tokenType: String = "Bearer", val expiresIn: Long)
