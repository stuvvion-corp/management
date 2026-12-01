package org.stuvvion.management.adminauth.adapter.input.web.controller

import jakarta.validation.Valid
import java.util.UUID
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ServerWebExchange
import org.stuvvion.management.shared.adapter.input.web.RequestContext
import org.stuvvion.management.adminauth.adapter.input.web.dto.request.ChangeRolesRequest
import org.stuvvion.management.adminauth.adapter.input.web.dto.request.CreateAdminRequest
import org.stuvvion.management.adminauth.adapter.input.web.dto.request.ReasonRequest
import org.stuvvion.management.adminauth.adapter.input.web.dto.request.ResetAdminMfaRequest
import org.stuvvion.management.adminauth.adapter.input.web.dto.response.AdminResponse
import org.stuvvion.management.adminauth.adapter.input.web.mapper.AdminAuthMapper
import org.stuvvion.management.adminauth.application.command.CreateAdminCommand
import org.stuvvion.management.adminauth.application.command.ResetAdminMfaCommand
import org.stuvvion.management.adminauth.application.port.input.ManageAdmins

/** Administración de administradores (scope users:security, solo platform-admin). */
@RestController
@RequestMapping("/api/v1/platform/admins")
class AdminUsersController(private val admins: ManageAdmins) {

    @GetMapping
    suspend fun list(@RequestParam(defaultValue = "50") limit: Int): List<AdminResponse> = admins.list(limit).map { AdminAuthMapper.toResponse(it) }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun create(@AuthenticationPrincipal jwt: Jwt, @Valid @RequestBody b: CreateAdminRequest, ex: ServerWebExchange): AdminResponse =
        AdminAuthMapper.toResponse(admins.create(RequestContext.actor(jwt), CreateAdminCommand(b.email, b.displayName, b.roles), AdminAuthMapper.client(ex)))

    @PatchMapping("/{id}/roles")
    suspend fun roles(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @Valid @RequestBody b: ChangeRolesRequest, ex: ServerWebExchange): AdminResponse =
        AdminAuthMapper.toResponse(admins.setRoles(RequestContext.actor(jwt), id, b.roles, b.reason, AdminAuthMapper.client(ex)))

    @PostMapping("/{id}/disable")
    suspend fun disable(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @Valid @RequestBody b: ReasonRequest, ex: ServerWebExchange): AdminResponse =
        AdminAuthMapper.toResponse(admins.setEnabled(RequestContext.actor(jwt), id, false, b.reason, AdminAuthMapper.client(ex)))

    @PostMapping("/{id}/enable")
    suspend fun enable(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @Valid @RequestBody b: ReasonRequest, ex: ServerWebExchange): AdminResponse =
        AdminAuthMapper.toResponse(admins.setEnabled(RequestContext.actor(jwt), id, true, b.reason, AdminAuthMapper.client(ex)))

    @PostMapping("/{id}/revoke-sessions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    suspend fun revoke(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @Valid @RequestBody b: ReasonRequest, ex: ServerWebExchange) =
        admins.revokeSessions(RequestContext.actor(jwt), id, b.reason, AdminAuthMapper.client(ex))

    @PostMapping("/{id}/resend-invitation")
    @ResponseStatus(HttpStatus.ACCEPTED)
    suspend fun resend(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, ex: ServerWebExchange) =
        admins.resendInvitation(RequestContext.actor(jwt), id, AdminAuthMapper.client(ex))

    @PostMapping("/{id}/reset-mfa")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    suspend fun resetMfa(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @Valid @RequestBody b: ResetAdminMfaRequest, ex: ServerWebExchange) =
        admins.resetMfa(RequestContext.actor(jwt), ResetAdminMfaCommand(id, b.reason, b.approvalId), AdminAuthMapper.client(ex))
}
