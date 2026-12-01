package org.stuvvion.management.serviceauth.adapter.input.web.controller

import java.nio.charset.StandardCharsets
import java.util.Base64
import kotlinx.coroutines.reactor.awaitSingle
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ServerWebExchange
import org.stuvvion.management.serviceauth.adapter.input.web.dto.response.OAuthErrorResponse
import org.stuvvion.management.serviceauth.adapter.input.web.dto.response.OAuthTokenResponse
import org.stuvvion.management.serviceauth.application.port.input.IssueServiceToken

/**
 * OAuth2 token endpoint of Management for first-party apps (grant `client_credentials` only). Credentials come from the form body or HTTP Basic.
 * Every credential failure returns the same 401 `invalid_client`, so callers cannot tell an unknown client from a wrong secret.
 */
@RestController
@RequestMapping("/api/v1/oauth")
class OAuthTokenController(private val issuer: IssueServiceToken) {

    @PostMapping("/token", consumes = [MediaType.APPLICATION_FORM_URLENCODED_VALUE], produces = [MediaType.APPLICATION_JSON_VALUE])
    suspend fun token(exchange: ServerWebExchange): ResponseEntity<Any> {
        val form = exchange.formData.awaitSingle()
        if (form.getFirst("grant_type") != "client_credentials") return error(HttpStatus.BAD_REQUEST, "unsupported_grant_type")
        val (basicId, basicSecret) = basic(exchange.request.headers.getFirst(HttpHeaders.AUTHORIZATION))
        val clientId = (basicId ?: form.getFirst("client_id"))?.takeIf { it.length in 1..128 } ?: return invalidClient()
        val secret = (basicSecret ?: form.getFirst("client_secret"))?.takeIf { it.length in 1..256 } ?: return invalidClient()
        val scopes = form.getFirst("scope")?.split(' ')?.filter { it.isNotBlank() }?.toSet()?.takeIf { it.size <= 40 }
        val token = issuer.clientCredentials(clientId, secret, scopes) ?: return invalidClient()
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store").header("Pragma", "no-cache")
            .body(OAuthTokenResponse(token.accessToken, "Bearer", token.expiresInSeconds, token.scopes.sorted().joinToString(" ")))
    }

    private fun basic(header: String?): Pair<String?, String?> {
        if (header == null || !header.startsWith("Basic ", ignoreCase = true)) return null to null
        val decoded = runCatching { String(Base64.getDecoder().decode(header.substring(6).trim()), StandardCharsets.UTF_8) }.getOrNull() ?: return null to null
        val i = decoded.indexOf(':')
        return if (i <= 0) null to null else decoded.substring(0, i) to decoded.substring(i + 1)
    }

    private fun invalidClient(): ResponseEntity<Any> = error(HttpStatus.UNAUTHORIZED, "invalid_client")

    private fun error(status: HttpStatus, code: String): ResponseEntity<Any> =
        ResponseEntity.status(status).header(HttpHeaders.CACHE_CONTROL, "no-store").body(OAuthErrorResponse(code))
}
