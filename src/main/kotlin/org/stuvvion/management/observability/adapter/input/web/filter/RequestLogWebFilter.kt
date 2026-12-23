package org.stuvvion.management.observability.adapter.input.web.filter

import java.time.Clock
import java.util.Optional
import java.util.UUID
import org.springframework.core.Ordered
import org.springframework.security.core.context.ReactiveSecurityContextHolder
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import org.springframework.web.ErrorResponse
import org.springframework.web.reactive.HandlerMapping
import org.springframework.web.server.ServerWebExchange
import org.springframework.web.server.WebFilter
import org.springframework.web.server.WebFilterChain
import org.springframework.web.util.pattern.PathPattern
import org.stuvvion.management.observability.application.service.RequestLogBuffer
import org.stuvvion.management.observability.domain.model.Caller
import org.stuvvion.management.observability.domain.model.RequestLog
import org.stuvvion.management.shared.adapter.input.web.ERROR_TYPE_ATTRIBUTE
import org.stuvvion.management.shared.adapter.input.web.REQUEST_ID_HEADER
import reactor.core.publisher.Mono

/**
 * Registra las peticiones a la API y devuelve `X-Request-Id`. Va entre la seguridad, que identifica a quien llama, y el límite de
 * peticiones, para que también se vean los 429. Las rutas públicas solo se registran si fallan por nuestra culpa (5xx): así nadie puede
 * llenar la tabla sin identificarse. Consultar la propia observabilidad no cuenta como tráfico.
 */
class RequestLogWebFilter(private val buffer: RequestLogBuffer, private val clock: Clock) : WebFilter, Ordered {

    override fun getOrder(): Int = ORDER_BEFORE_RATE_LIMIT

    override fun filter(exchange: ServerWebExchange, chain: WebFilterChain): Mono<Void> {
        val path = exchange.request.path.value()
        if (!path.startsWith("/api/") || path.startsWith("/api/v1/platform/observability")) return chain.filter(exchange)
        return ReactiveSecurityContextHolder.getContext()
            .map { Optional.ofNullable((it.authentication as? JwtAuthenticationToken)?.token) }.defaultIfEmpty(Optional.empty())
            .flatMap { recorded(exchange, chain, it.orElse(null)) }
    }

    private fun recorded(exchange: ServerWebExchange, chain: WebFilterChain, jwt: Jwt?): Mono<Void> {
        val requestId = UUID.randomUUID()
        val start = System.nanoTime()
        exchange.response.headers.set(REQUEST_ID_HEADER, requestId.toString())
        var failure: Throwable? = null
        return chain.filter(exchange).doOnError { failure = it }.doFinally {
            runCatching { entry(exchange, jwt, requestId, start, failure).takeIf { it.caller != Caller.ANONYMOUS || it.status >= 500 }?.let(buffer::record) }
        }
    }

    private fun entry(ex: ServerWebExchange, jwt: Jwt?, requestId: UUID, start: Long, failure: Throwable?): RequestLog {
        val caller = when (jwt?.getClaimAsString("actor_type")) {
            null -> Caller.ANONYMOUS
            "SERVICE" -> Caller.SERVICE
            "TENANT_USER" -> Caller.CUSTOMER
            else -> Caller.ADMIN
        }
        return RequestLog(
            requestId, caller, jwt?.takeIf { caller == Caller.SERVICE }?.let { it.getClaimAsString("app_key") ?: it.subject }?.take(80),
            jwt?.getClaimAsString("org_id")?.let { runCatching { UUID.fromString(it) }.getOrNull() }, ex.request.method.name().take(8),
            (ex.getAttribute<PathPattern>(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE)?.patternString?.takeUnless { it == "/**" } ?: "(no route)").take(200),
            when (failure) {
                null -> ex.response.statusCode?.value() ?: 200
                is ErrorResponse -> failure.statusCode.value()
                else -> 500
            },
            ((System.nanoTime() - start) / 1_000_000).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            (ex.getAttribute<String>(ERROR_TYPE_ATTRIBUTE) ?: failure?.javaClass?.simpleName)?.take(80), clock.instant(),
        )
    }

    companion object {
        const val ORDER_BEFORE_RATE_LIMIT = -95
    }
}
