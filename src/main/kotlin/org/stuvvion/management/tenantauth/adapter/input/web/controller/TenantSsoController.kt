package org.stuvvion.management.tenantauth.adapter.input.web.controller

import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.server.ServerWebExchange
import org.stuvvion.management.shared.adapter.input.web.TokenClaims
import org.stuvvion.management.tenantauth.adapter.input.web.dto.request.ValidateLaunchRequest
import org.stuvvion.management.tenantauth.adapter.input.web.dto.response.SsoIdentityResponse
import org.stuvvion.management.tenantauth.adapter.input.web.mapper.TenantAuthMapper
import org.stuvvion.management.tenantauth.application.port.input.TenantAppAccess

/**
 * Lo llaman las APPS (cuenta de servicio de Management (serviceauth) con scope `tenant:sso:validate` y claim `app_key`) para canjear el código de un
 * cliente. La app solo puede canjear códigos emitidos PARA ella.
 */
@RestController
@RequestMapping("/api/v1/tenant/sso")
class TenantSsoController(private val apps: TenantAppAccess) {

    @PostMapping("/validate")
    suspend fun validate(@Valid @RequestBody body: ValidateLaunchRequest, @AuthenticationPrincipal jwt: Jwt, exchange: ServerWebExchange): SsoIdentityResponse {
        val identity = apps.validateLaunch(TokenClaims.appKey(jwt), body.code, TenantAuthMapper.client(exchange))
            ?: throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "invalid or expired code")
        return TenantAuthMapper.toResponse(identity)
    }
}
