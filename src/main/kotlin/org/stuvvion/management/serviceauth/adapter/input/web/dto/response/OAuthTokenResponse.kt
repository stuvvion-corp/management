package org.stuvvion.management.serviceauth.adapter.input.web.dto.response

import com.fasterxml.jackson.annotation.JsonProperty

/** RFC 6749 §5.1 shape, so standard OAuth2 client libraries work unchanged. */
data class OAuthTokenResponse(
    @field:JsonProperty("access_token") val accessToken: String,
    @field:JsonProperty("token_type") val tokenType: String = "Bearer",
    @field:JsonProperty("expires_in") val expiresIn: Long,
    @field:JsonProperty("scope") val scope: String,
)

data class OAuthErrorResponse(val error: String, @field:JsonProperty("error_description") val errorDescription: String? = null)

data class ServiceAccountResponse(
    val clientId: String, val description: String, val scopes: List<String>, val appKey: String?, val enabled: Boolean,
    val lastUsedAt: String?, val rotatedAt: String?, val createdAt: String,
)

/** Contains the secret: returned once, never stored in clear. */
data class ServiceAccountSecretResponse(val clientId: String, val clientSecret: String, val scopes: List<String>)
