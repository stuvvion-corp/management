package org.stuvvion.management.shared.adapter.input.web

import java.security.Principal
import java.time.Duration
import kotlinx.coroutines.reactor.mono
import org.springframework.core.Ordered
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.web.server.ServerWebExchange
import org.springframework.web.server.WebFilter
import org.springframework.web.server.WebFilterChain
import org.stuvvion.management.shared.application.port.input.CheckRateLimit
import reactor.core.publisher.Mono

class RateLimitWebFilter(
    private val rateLimit: CheckRateLimit,
    private val defaultPerMinute: Int,
    private val ingestPerMinute: Int,
    private val writePerMinute: Int,
) : WebFilter, Ordered {

    override fun getOrder(): Int = ORDER_AFTER_SECURITY

    override fun filter(exchange: ServerWebExchange, chain: WebFilterChain): Mono<Void> {
        val path = exchange.request.path.value()
        if (path.startsWith("/actuator") || path.startsWith("/v3/api-docs") || path.startsWith("/swagger-ui") ||
            path.startsWith("/api/v1/payments/webhooks/")) return chain.filter(exchange)

        val (bucket, limit) = classify(exchange.request.method, path)
        return exchange.getPrincipal<Principal>()
            .map { it.name }
            .defaultIfEmpty(exchange.request.remoteAddress?.address?.hostAddress ?: "unknown")
            .flatMap { who ->
                mono { rateLimit.check("$bucket:$who", limit, Duration.ofMinutes(1)) }
            }
            .flatMap { decision ->
                exchange.response.headers.set("X-RateLimit-Remaining", decision.remaining.toString())
                if (decision.allowed) {
                    chain.filter(exchange)
                } else {
                    exchange.response.statusCode = HttpStatus.TOO_MANY_REQUESTS
                    exchange.response.headers.set("Retry-After", decision.retryAfterSeconds.toString())
                    exchange.response.setComplete()
                }
            }
    }

    private fun classify(method: HttpMethod?, path: String): Pair<String, Int> = when {
        method == HttpMethod.POST && path == "/api/v1/usage/events" -> "ingest" to ingestPerMinute
        // Credential endpoints are unauthenticated: bucket by IP with a low ceiling (brute force); lockout is per account on top.
        method == HttpMethod.POST && (path == "/api/v1/oauth/token" || path.endsWith("/auth/login") || path.endsWith("/auth/refresh")) -> "credentials" to CREDENTIALS_PER_MINUTE
        method != HttpMethod.GET && method != HttpMethod.HEAD -> "write" to writePerMinute
        else -> "read" to defaultPerMinute
    }

    companion object {
        const val ORDER_AFTER_SECURITY = -90
        const val CREDENTIALS_PER_MINUTE = 30
    }
}