package org.stuvvion.management.config

import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder
import reactor.core.publisher.Mono

/**
 * Varios emisores de confianza: Management (administradores, clientes y cuentas de servicio; un `iss` distinto para cada uno).
 * Se elige por el claim `iss` SIN validar; el decodificador elegido valida firma, emisor, audiencia y vigencia de verdad.
 */
class IssuerRoutingJwtDecoder(
    private val routes: List<Pair<(String) -> Boolean, ReactiveJwtDecoder>>,
    private val fallback: ReactiveJwtDecoder,
) : ReactiveJwtDecoder {
    override fun decode(token: String): Mono<Jwt> = (routes.firstOrNull { it.first(token) }?.second ?: fallback).decode(token)
}
