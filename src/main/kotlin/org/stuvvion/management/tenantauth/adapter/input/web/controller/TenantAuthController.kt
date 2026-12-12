package org.stuvvion.management.tenantauth.adapter.input.web.controller

import jakarta.validation.Valid
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.server.ServerWebExchange
import org.stuvvion.management.tenantauth.adapter.input.web.SsoCookieSettings
import org.stuvvion.management.tenantauth.adapter.input.web.dto.request.RegisterTenantRequest
import org.stuvvion.management.tenantauth.adapter.input.web.dto.request.TenantEmailRequest
import org.stuvvion.management.tenantauth.adapter.input.web.dto.request.TenantLoginRequest
import org.stuvvion.management.tenantauth.adapter.input.web.dto.request.TenantRefreshRequest
import org.stuvvion.management.tenantauth.adapter.input.web.dto.request.TenantResetPasswordRequest
import org.stuvvion.management.tenantauth.adapter.input.web.dto.request.TenantTokenRequest
import org.stuvvion.management.tenantauth.adapter.input.web.dto.response.TenantTokenResponse
import org.stuvvion.management.tenantauth.adapter.input.web.mapper.TenantAuthMapper
import org.stuvvion.management.tenantauth.application.command.RegisterTenantCommand
import org.stuvvion.management.tenantauth.application.port.input.AuthenticateTenant
import org.stuvvion.management.tenantauth.application.port.input.RecoverTenantPassword
import org.stuvvion.management.tenantauth.application.port.input.RegisterTenant

/**
 * Autenticación de CLIENTES (quienes contratan los servicios). Es la ÚNICA puerta de identidad de clientes para todo el ecosistema:
 * ni el CMS ni el e-commerce tienen login/registro propios. Las respuestas públicas son deliberadamente genéricas (anti-enumeración).
 */
@RestController
@RequestMapping("/api/v1/tenant/auth")
class TenantAuthController(
    private val registration: RegisterTenant,
    private val auth: AuthenticateTenant,
    private val recovery: RecoverTenantPassword,
    private val cookie: SsoCookieSettings,
) {
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    suspend fun register(@Valid @RequestBody body: RegisterTenantRequest, exchange: ServerWebExchange) =
        registration.register(
            RegisterTenantCommand(body.organizationName, body.displayName, body.email, body.password, body.acceptTerms),
            TenantAuthMapper.client(exchange),
        )

    @PostMapping("/verify-email")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    suspend fun verifyEmail(@Valid @RequestBody body: TenantTokenRequest, exchange: ServerWebExchange) {
        if (!registration.verifyEmail(body.token, TenantAuthMapper.client(exchange))) throw ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid or expired token")
    }

    @PostMapping("/resend-verification")
    @ResponseStatus(HttpStatus.ACCEPTED)
    suspend fun resend(@Valid @RequestBody body: TenantEmailRequest, exchange: ServerWebExchange) =
        registration.resendVerification(body.email, TenantAuthMapper.client(exchange))

    @PostMapping("/login")
    suspend fun login(@Valid @RequestBody body: TenantLoginRequest, exchange: ServerWebExchange): TenantTokenResponse =
        TenantAuthMapper.toResponse(auth.login(body.email, body.password, TenantAuthMapper.client(exchange)) ?: throw invalid())

    @PostMapping("/refresh")
    suspend fun refresh(@Valid @RequestBody body: TenantRefreshRequest, exchange: ServerWebExchange): TenantTokenResponse =
        TenantAuthMapper.toResponse(auth.refresh(body.refreshToken, TenantAuthMapper.client(exchange)) ?: throw invalid())

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    suspend fun logout(@AuthenticationPrincipal jwt: Jwt, exchange: ServerWebExchange) =
        auth.logout(TenantAuthMapper.userId(jwt), TenantAuthMapper.sessionId(jwt), TenantAuthMapper.client(exchange))

    @PostMapping("/forgot-password")
    @ResponseStatus(HttpStatus.ACCEPTED)
    suspend fun forgot(@Valid @RequestBody body: TenantEmailRequest, exchange: ServerWebExchange) =
        recovery.forgotPassword(body.email, TenantAuthMapper.client(exchange))

    @PostMapping("/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    suspend fun reset(@Valid @RequestBody body: TenantResetPasswordRequest, exchange: ServerWebExchange) =
        recovery.resetPassword(body.token, body.newPassword, TenantAuthMapper.client(exchange))

    /** Starts the shared sign-in for this browser: sets the HttpOnly cookie for the signed-in customer. Call it after signing in. */
    @PostMapping("/sso-cookie")
    suspend fun openSso(@AuthenticationPrincipal jwt: Jwt, exchange: ServerWebExchange): ResponseEntity<Void> {
        val token = auth.openSso(TenantAuthMapper.userId(jwt), TenantAuthMapper.sessionId(jwt), TenantAuthMapper.client(exchange)) ?: throw invalid()
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie.issue(token).toString()).build()
    }

    /** An app without a session asks for one using the shared cookie. Only the configured web origins may do it. */
    @PostMapping("/session")
    suspend fun session(exchange: ServerWebExchange): TenantTokenResponse {
        requireAllowedOrigin(exchange)
        val token = exchange.request.cookies.getFirst(cookie.name)?.value?.takeIf { it.isNotBlank() } ?: throw invalid()
        return TenantAuthMapper.toResponse(auth.exchangeSso(token, TenantAuthMapper.client(exchange)) ?: throw invalid())
    }

    /** Signs out of the shared session (and clears the cookie). The app's own session is closed with `/logout`. */
    @PostMapping("/sso-logout")
    suspend fun ssoLogout(exchange: ServerWebExchange): ResponseEntity<Void> {
        requireAllowedOrigin(exchange)
        exchange.request.cookies.getFirst(cookie.name)?.value?.takeIf { it.isNotBlank() }?.let { auth.closeSso(it, TenantAuthMapper.client(exchange)) }
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie.clear().toString()).build()
    }

    private fun requireAllowedOrigin(exchange: ServerWebExchange) {
        if (!cookie.originAllowed(exchange.request.headers.getFirst(HttpHeaders.ORIGIN))) throw ResponseStatusException(HttpStatus.FORBIDDEN, "origin not allowed")
    }

    private fun invalid() = ResponseStatusException(HttpStatus.UNAUTHORIZED, "invalid credentials")
}
