package org.stuvvion.management.adminauth.adapter.input.web.dto.response

data class LoginResponse(val status: String, val accessToken: String? = null, val refreshToken: String? = null, val tokenType: String? = null, val expiresIn: Long? = null, val challengeToken: String? = null)
