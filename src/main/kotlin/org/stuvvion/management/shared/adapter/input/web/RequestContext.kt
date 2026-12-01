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

    fun correlationId(raw: String?): String? = raw?.takeIf { CORRELATION.matches(it) }
}