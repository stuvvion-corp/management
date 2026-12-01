package org.stuvvion.management.serviceauth.application.result

data class ServiceToken(val accessToken: String, val expiresInSeconds: Long, val scopes: Set<String>)

/** Secret returned only once, at creation or rotation. */
data class CreatedServiceAccount(val clientId: String, val clientSecret: String, val scopes: Set<String>)
