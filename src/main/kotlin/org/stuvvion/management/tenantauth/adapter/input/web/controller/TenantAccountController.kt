package org.stuvvion.management.tenantauth.adapter.input.web.controller

import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ServerWebExchange
import org.stuvvion.management.tenantauth.adapter.input.web.dto.request.ChangeTenantPasswordRequest
import org.stuvvion.management.tenantauth.adapter.input.web.dto.request.InviteMemberRequest
import org.stuvvion.management.tenantauth.adapter.input.web.dto.response.TenantMemberResponse
import org.stuvvion.management.tenantauth.adapter.input.web.dto.response.TenantProfileResponse
import org.stuvvion.management.tenantauth.adapter.input.web.mapper.TenantAuthMapper
import org.stuvvion.management.tenantauth.application.port.input.ManageTenantAccount

/** Panel del cliente: su perfil, contraseña y equipo. Cuotas, planes y facturas las sirven los endpoints existentes (`/entitlements`, `/usage`, `/plans`, `/invoices`) con el mismo token. */
@RestController
@RequestMapping("/api/v1/tenant")
class TenantAccountController(private val account: ManageTenantAccount) {

    @GetMapping("/me")
    suspend fun me(@AuthenticationPrincipal jwt: Jwt): TenantProfileResponse = TenantAuthMapper.toResponse(account.profile(TenantAuthMapper.userId(jwt)))

    @PutMapping("/me/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    suspend fun changePassword(@Valid @RequestBody body: ChangeTenantPasswordRequest, @AuthenticationPrincipal jwt: Jwt, exchange: ServerWebExchange) =
        account.changePassword(TenantAuthMapper.userId(jwt), TenantAuthMapper.sessionId(jwt), body.currentPassword, body.newPassword, TenantAuthMapper.client(exchange))

    @GetMapping("/members")
    suspend fun members(@AuthenticationPrincipal jwt: Jwt): List<TenantMemberResponse> =
        account.members(TenantAuthMapper.userId(jwt)).map(TenantAuthMapper::toResponse)

    @PostMapping("/members")
    @ResponseStatus(HttpStatus.ACCEPTED)
    suspend fun invite(@Valid @RequestBody body: InviteMemberRequest, @AuthenticationPrincipal jwt: Jwt, exchange: ServerWebExchange) =
        account.invite(TenantAuthMapper.userId(jwt), body.email, body.displayName, TenantAuthMapper.client(exchange))
}
