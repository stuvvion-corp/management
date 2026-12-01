package org.stuvvion.management.adminauth.adapter.input.web.controller

import jakarta.validation.Valid
import java.util.UUID
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ServerWebExchange
import org.stuvvion.management.adminauth.adapter.input.web.dto.request.ChangePasswordRequest
import org.stuvvion.management.adminauth.adapter.input.web.dto.request.PasswordConfirmationRequest
import org.stuvvion.management.adminauth.adapter.input.web.dto.request.TwoFactorCodeRequest
import org.stuvvion.management.adminauth.adapter.input.web.dto.response.AccountResponse
import org.stuvvion.management.adminauth.adapter.input.web.dto.response.AuthSessionResponse
import org.stuvvion.management.adminauth.adapter.input.web.dto.response.RecoveryCodesResponse
import org.stuvvion.management.adminauth.adapter.input.web.dto.response.TwoFactorSetupResponse
import org.stuvvion.management.adminauth.adapter.input.web.mapper.AdminAuthMapper
import org.stuvvion.management.adminauth.application.port.input.ManageMyAccount

/** Cuenta propia del administrador. Siempre opera sobre el sujeto del token (nunca un id de la URL para datos de otro usuario). */
@RestController
@RequestMapping("/api/v1/me/account")
class MyAccountController(private val account: ManageMyAccount) {

    @GetMapping
    suspend fun me(@AuthenticationPrincipal jwt: Jwt): AccountResponse = AdminAuthMapper.toResponse(account.overview(AdminAuthMapper.userId(jwt)))

    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    suspend fun changePassword(@AuthenticationPrincipal jwt: Jwt, @Valid @RequestBody b: ChangePasswordRequest, ex: ServerWebExchange) =
        account.changePassword(AdminAuthMapper.userId(jwt), AdminAuthMapper.sessionId(jwt), b.currentPassword, b.newPassword, AdminAuthMapper.client(ex))

    @PostMapping("/two-factor")
    suspend fun beginTwoFactor(@AuthenticationPrincipal jwt: Jwt, @Valid @RequestBody b: PasswordConfirmationRequest, ex: ServerWebExchange): TwoFactorSetupResponse =
        account.beginTwoFactor(AdminAuthMapper.userId(jwt), b.password, AdminAuthMapper.client(ex)).let { TwoFactorSetupResponse(it.secret, it.otpauthUri) }

    @PostMapping("/two-factor/confirm")
    suspend fun confirmTwoFactor(@AuthenticationPrincipal jwt: Jwt, @Valid @RequestBody b: TwoFactorCodeRequest, ex: ServerWebExchange): RecoveryCodesResponse =
        RecoveryCodesResponse(account.confirmTwoFactor(AdminAuthMapper.userId(jwt), b.code, AdminAuthMapper.client(ex)))

    @PostMapping("/two-factor/disable")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    suspend fun disableTwoFactor(@AuthenticationPrincipal jwt: Jwt, @Valid @RequestBody b: PasswordConfirmationRequest, ex: ServerWebExchange) =
        account.disableTwoFactor(AdminAuthMapper.userId(jwt), b.password, AdminAuthMapper.client(ex))

    @PostMapping("/two-factor/recovery-codes")
    suspend fun regenerate(@AuthenticationPrincipal jwt: Jwt, @Valid @RequestBody b: PasswordConfirmationRequest, ex: ServerWebExchange): RecoveryCodesResponse =
        RecoveryCodesResponse(account.regenerateRecoveryCodes(AdminAuthMapper.userId(jwt), b.password, AdminAuthMapper.client(ex)))

    @GetMapping("/sessions")
    suspend fun sessions(@AuthenticationPrincipal jwt: Jwt): List<AuthSessionResponse> {
        val current = runCatching { AdminAuthMapper.sessionId(jwt) }.getOrNull()
        return account.sessions(AdminAuthMapper.userId(jwt)).map { AdminAuthMapper.toResponse(it, current) }
    }

    @DeleteMapping("/sessions/{sessionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    suspend fun revoke(@AuthenticationPrincipal jwt: Jwt, @PathVariable sessionId: UUID, ex: ServerWebExchange) =
        account.revokeSession(AdminAuthMapper.userId(jwt), sessionId, AdminAuthMapper.client(ex))

    /** Cierra todas las sesiones menos la actual. */
    @PostMapping("/logout-others")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    suspend fun logoutOthers(@AuthenticationPrincipal jwt: Jwt, ex: ServerWebExchange) =
        account.logoutEverywhere(AdminAuthMapper.userId(jwt), AdminAuthMapper.sessionId(jwt), AdminAuthMapper.client(ex))
}
