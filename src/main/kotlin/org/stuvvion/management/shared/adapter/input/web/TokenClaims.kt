package org.stuvvion.management.shared.adapter.input.web

import java.util.UUID
import org.springframework.http.HttpStatus
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.server.ResponseStatusException

object TokenClaims {
    fun scopes(jwt: Jwt): Set<String> {
        val fromScope = when (val raw = jwt.claims["scope"]) {
            is String -> raw.split(' ').filter { it.isNotBlank() }
            is Collection<*> -> raw.filterIsInstance<String>()
            else -> emptyList()
        }
        val fromScp = (jwt.claims["scp"] as? Collection<*>)?.filterIsInstance<String>().orEmpty()
        return (fromScope + fromScp).toSet()
    }

    fun organizationId(jwt: Jwt): UUID =
        jwt.getClaimAsString("org_id")?.let { runCatching { UUID.fromString(it) }.getOrNull() } ?: throw forbidden()

    fun appKey(jwt: Jwt): String = jwt.getClaimAsString("app_key")?.takeIf { it.isNotBlank() } ?: throw forbidden()

    fun forbidden() = ResponseStatusException(HttpStatus.FORBIDDEN, "forbidden")
}