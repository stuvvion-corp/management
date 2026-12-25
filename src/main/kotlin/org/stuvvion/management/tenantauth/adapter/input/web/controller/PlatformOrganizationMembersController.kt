package org.stuvvion.management.tenantauth.adapter.input.web.controller

import jakarta.validation.Valid
import java.util.UUID
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.shared.adapter.input.web.RequestContext
import org.stuvvion.management.tenantauth.adapter.input.web.dto.request.PlatformInviteMemberRequest
import org.stuvvion.management.tenantauth.adapter.input.web.dto.request.TenantEmailRequest
import org.stuvvion.management.tenantauth.adapter.input.web.dto.response.TenantMemberResponse
import org.stuvvion.management.tenantauth.adapter.input.web.mapper.TenantAuthMapper
import org.stuvvion.management.tenantauth.application.port.input.ManageOrganizationMembers
import org.stuvvion.management.tenantauth.domain.model.TenantRole

/** Customer accounts of an organization, seen and invited from Manager by platform administrators (organizations:read / :write). */
@RestController
@RequestMapping("/api/v1/platform/organizations/{organizationId}/members")
class PlatformOrganizationMembersController(private val members: ManageOrganizationMembers) {

    @GetMapping
    suspend fun list(@PathVariable organizationId: UUID): List<TenantMemberResponse> =
        members.list(organizationId).map(TenantAuthMapper::toResponse)

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun invite(
        @PathVariable organizationId: UUID,
        @Valid @RequestBody body: PlatformInviteMemberRequest,
        @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): TenantMemberResponse =
        TenantAuthMapper.toResponse(
            members.invite(
                organizationId, body.email, body.displayName, body.role ?: TenantRole.OWNER,
                RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
            ),
        )

    @PutMapping("/{memberId}/email")
    suspend fun changeEmail(
        @PathVariable organizationId: UUID,
        @PathVariable memberId: UUID,
        @Valid @RequestBody body: TenantEmailRequest,
        @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): TenantMemberResponse =
        TenantAuthMapper.toResponse(
            members.changeEmail(organizationId, memberId, body.email, RequestContext.actor(jwt), RequestContext.correlationId(correlationId)),
        )
}
