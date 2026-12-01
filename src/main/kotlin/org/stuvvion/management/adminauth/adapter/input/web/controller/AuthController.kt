package org.stuvvion.management.adminauth.adapter.input.web.controller

import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.server.ServerWebExchange
import org.stuvvion.management.adminauth.adapter.input.web.dto.request.ForgotPasswordRequest
import org.stuvvion.management.adminauth.adapter.input.web.dto.request.LoginRequest
import org.stuvvion.management.adminauth.adapter.input.web.dto.request.RefreshRequest
import org.stuvvion.management.adminauth.adapter.input.web.dto.request.ResetPasswordRequest
import org.stuvvion.management.adminauth.adapter.input.web.dto.request.TwoFactorChallengeRequest
import org.stuvvion.management.adminauth.adapter.input.web.dto.response.LoginResponse
import org.stuvvion.management.adminauth.adapter.input.web.dto.response.TokenResponse
import org.stuvvion.management.adminauth.adapter.input.web.mapper.AdminAuthMapper
import org.stuvvion.management.adminauth.application.port.input.Authenticate
import org.stuvvion.management.adminauth.application.port.input.RecoverPassword
import org.stuvvion.management.adminauth.application.result.LoginResult

/** Rutas públicas de autenticación (equivalentes a las de Laravel Fortify). Respuestas deliberadamente genéricas. */
@RestController
@RequestMapping("/api/v1/auth")
class AuthController(private val auth: Authenticate, private val recovery: RecoverPassword) {

    @PostMapping("/login")
    suspend fun login(@Valid @RequestBody body: LoginRequest, exchange: ServerWebExchange): LoginResponse =
        when (val r = auth.login(body.email, body.password, AdminAuthMapper.client(exchange))) {
            is LoginResult.Success -> LoginResponse("AUTHENTICATED", r.tokens.accessToken, r.tokens.refreshToken, "Bearer", r.tokens.expiresInSeconds)
            is LoginResult.MfaRequired -> LoginResponse("MFA_REQUIRED", challengeToken = r.challengeToken)
            LoginResult.Rejected -> throw invalid()
        }

    @PostMapping("/two-factor-challenge")
    suspend fun twoFactor(@Valid @RequestBody body: TwoFactorChallengeRequest, exchange: ServerWebExchange): TokenResponse {
        if ((body.code == null) == (body.recoveryCode == null)) throw ResponseStatusException(HttpStatus.BAD_REQUEST, "send either code or recoveryCode")
        return AdminAuthMapper.toResponse(auth.twoFactorChallenge(body.challengeToken, body.code, body.recoveryCode, AdminAuthMapper.client(exchange)) ?: throw invalid())
    }

    @PostMapping("/refresh")
    suspend fun refresh(@Valid @RequestBody body: RefreshRequest, exchange: ServerWebExchange): TokenResponse =
        AdminAuthMapper.toResponse(auth.refresh(body.refreshToken, AdminAuthMapper.client(exchange)) ?: throw invalid())

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    suspend fun logout(@AuthenticationPrincipal jwt: Jwt, exchange: ServerWebExchange) =
        auth.logout(AdminAuthMapper.userId(jwt), AdminAuthMapper.sessionId(jwt), AdminAuthMapper.client(exchange))

    @PostMapping("/forgot-password")
    @ResponseStatus(HttpStatus.ACCEPTED)
    suspend fun forgot(@Valid @RequestBody body: ForgotPasswordRequest, exchange: ServerWebExchange) =
        recovery.forgotPassword(body.email, AdminAuthMapper.client(exchange))

    @PostMapping("/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    suspend fun reset(@Valid @RequestBody body: ResetPasswordRequest, exchange: ServerWebExchange) =
        recovery.resetPassword(body.token, body.newPassword, AdminAuthMapper.client(exchange))

    private fun invalid() = ResponseStatusException(HttpStatus.UNAUTHORIZED, "invalid credentials")
}
