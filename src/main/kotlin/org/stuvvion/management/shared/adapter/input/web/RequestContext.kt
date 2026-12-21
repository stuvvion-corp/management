package org.stuvvion.management.shared.adapter.input.web

import org.springframework.security.oauth2.jwt.Jwt
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType

object RequestContext {
    private val CORRELATION = Regex("^[A-Za-z0-9._-]{1,64}$")

    fun actor(jwt: Jwt): Actor {
        // Clientes (token propio de Management): NO son SERVICE (los controladores los tratan como Tenant por `org_id`); el catálogo de
        // tipos de actor de auditoría es cerrado, así que se etiquetan por prefijo del id: `tenant-user:<id>`.
        if (jwt.getClaimAsString("actor_type") == "TENANT_USER") return Actor("tenant-user:${jwt.subject ?: throw InvalidInputException("token without subject")}", ActorType.PLATFORM_USER)
        val type = when (jwt.getClaimAsString("actor_type")) {
            "SERVICE" -> ActorType.SERVICE
            "SYSTEM" -> ActorType.SYSTEM
            else -> ActorType.PLATFORM_USER
        }
        return Actor(jwt.subject ?: throw InvalidInputException("token without subject"), type)
    }

    /** Scopes que se derivan de los roles de plataforma del token (los tokens de admin no llevan claim `scope`). */
    fun roleScopes(jwt: Jwt): Set<String> {
        val roles = (jwt.getClaim<Map<String, Any?>>("realm_access")?.get("roles") as? Collection<*>)?.filterIsInstance<String>().orEmpty()
        return org.stuvvion.management.shared.domain.service.PlatformRoleScopes.scopesFor(roles)
    }

    /** True when the platform roles carried by the token translate to [scope]. */
    fun hasScope(jwt: Jwt, scope: String): Boolean = scope in roleScopes(jwt)

    fun correlationId(raw: String?): String? = raw?.takeIf { CORRELATION.matches(it) }
}