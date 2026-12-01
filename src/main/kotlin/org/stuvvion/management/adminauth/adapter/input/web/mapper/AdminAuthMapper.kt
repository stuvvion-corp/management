package org.stuvvion.management.adminauth.adapter.input.web.mapper

import java.util.UUID
import org.springframework.http.HttpStatus
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.server.ServerWebExchange
import org.stuvvion.management.adminauth.adapter.input.web.dto.response.AccountResponse
import org.stuvvion.management.adminauth.adapter.input.web.dto.response.AdminResponse
import org.stuvvion.management.adminauth.adapter.input.web.dto.response.AuthSessionResponse
import org.stuvvion.management.adminauth.adapter.input.web.dto.response.TokenResponse
import org.stuvvion.management.adminauth.application.command.ClientInfo
import org.stuvvion.management.adminauth.application.result.AccountOverview
import org.stuvvion.management.adminauth.application.result.IssuedTokens
import org.stuvvion.management.adminauth.domain.model.AdminSession
import org.stuvvion.management.adminauth.domain.model.AdminUser
import org.stuvvion.management.shared.adapter.input.web.RequestContext

object AdminAuthMapper {
    fun client(exchange: ServerWebExchange): ClientInfo = ClientInfo(
        ip = exchange.request.remoteAddress?.address?.hostAddress,
        userAgent = exchange.request.headers.getFirst("User-Agent"),
        correlationId = RequestContext.correlationId(exchange.request.headers.getFirst("X-Correlation-Id")),
    )

    fun userId(jwt: Jwt): UUID = runCatching { UUID.fromString(jwt.subject) }.getOrNull() ?: throw ResponseStatusException(HttpStatus.FORBIDDEN, "forbidden")

    fun sessionId(jwt: Jwt): UUID = runCatching { UUID.fromString(jwt.getClaimAsString("sid")) }.getOrNull() ?: throw ResponseStatusException(HttpStatus.FORBIDDEN, "forbidden")

    fun toResponse(t: IssuedTokens) = TokenResponse(t.accessToken, t.refreshToken, "Bearer", t.expiresInSeconds)

    fun toResponse(a: AccountOverview) = AccountResponse(a.id, a.email, a.displayName, a.roles, a.twoFactorEnabled, a.recoveryCodesRemaining)

    fun toResponse(s: AdminSession, current: UUID?) = AuthSessionResponse(s.id, s.ip, s.userAgent, s.createdAt, s.lastUsedAt, s.id == current)

    fun toResponse(u: AdminUser) = AdminResponse(u.id, u.email, u.displayName, u.roles.sorted().toSet(), u.enabled, u.mfaEnabled, u.lastLoginAt, u.createdAt)
}
