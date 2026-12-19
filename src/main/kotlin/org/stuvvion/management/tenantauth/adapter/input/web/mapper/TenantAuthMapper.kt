package org.stuvvion.management.tenantauth.adapter.input.web.mapper

import java.util.UUID
import org.springframework.http.HttpStatus
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.server.ServerWebExchange
import org.stuvvion.management.entitlements.api.model.TenantSubscriptionView
import org.stuvvion.management.shared.adapter.input.web.RequestContext
import org.stuvvion.management.tenantauth.adapter.input.web.dto.response.LaunchResponse
import org.stuvvion.management.tenantauth.adapter.input.web.dto.response.SsoIdentityResponse
import org.stuvvion.management.tenantauth.adapter.input.web.dto.response.TenantAppResponse
import org.stuvvion.management.tenantauth.adapter.input.web.dto.response.TenantMemberResponse
import org.stuvvion.management.tenantauth.adapter.input.web.dto.response.TenantProfileResponse
import org.stuvvion.management.tenantauth.adapter.input.web.dto.response.TenantSubscriptionResponse
import org.stuvvion.management.tenantauth.adapter.input.web.dto.response.TenantTokenResponse
import org.stuvvion.management.tenantauth.application.command.TenantClientInfo
import org.stuvvion.management.tenantauth.application.result.LaunchGrant
import org.stuvvion.management.tenantauth.application.result.SsoIdentity
import org.stuvvion.management.tenantauth.application.result.TenantAppView
import org.stuvvion.management.tenantauth.application.result.TenantMember
import org.stuvvion.management.tenantauth.application.result.TenantProfile
import org.stuvvion.management.tenantauth.application.result.TenantTokens

object TenantAuthMapper {
    fun client(exchange: ServerWebExchange): TenantClientInfo = TenantClientInfo(
        ip = exchange.request.remoteAddress?.address?.hostAddress,
        userAgent = exchange.request.headers.getFirst("User-Agent"),
        correlationId = RequestContext.correlationId(exchange.request.headers.getFirst("X-Correlation-Id")),
    )

    fun userId(jwt: Jwt): UUID = runCatching { UUID.fromString(jwt.subject) }.getOrNull() ?: throw forbidden()

    fun sessionId(jwt: Jwt): UUID = runCatching { UUID.fromString(jwt.getClaimAsString("sid")) }.getOrNull() ?: throw forbidden()

    private fun forbidden() = ResponseStatusException(HttpStatus.FORBIDDEN, "forbidden")

    fun toResponse(t: TenantTokens) = TenantTokenResponse(t.accessToken, t.refreshToken, "Bearer", t.expiresInSeconds)

    fun toResponse(p: TenantProfile) = TenantProfileResponse(p.userId, p.email, p.displayName, p.role, p.emailVerified, p.organizationId, p.organizationSlug, p.organizationName, p.lastLoginAt)

    fun toResponse(m: TenantMember) = TenantMemberResponse(m.userId, m.email, m.displayName, m.role, m.enabled, m.emailVerified, m.invitationPending, m.createdAt)

    fun toResponse(s: TenantSubscriptionView) = TenantSubscriptionResponse(s.subscriptionId, s.planVersionId, s.status, s.periodEnd, s.trialEnd, s.cancelAtPeriodEnd, s.pendingPlanVersionId)

    fun toResponse(a: TenantAppView) = TenantAppResponse(a.appKey, a.name, a.kind, a.subscription?.let(::toResponse), a.launchable)

    fun toResponse(g: LaunchGrant) = LaunchResponse(g.launchUrl, g.expiresInSeconds)

    fun toResponse(i: SsoIdentity) = SsoIdentityResponse(i.userId, i.email, i.displayName, i.role, i.emailVerified, i.organizationId, i.organizationSlug, i.organizationName, i.appKey, i.subscriptionStatus, i.planVersionId)
}
