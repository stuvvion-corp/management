package org.stuvvion.management.serviceauth.adapter.input.web.controller

import java.util.UUID
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import org.stuvvion.management.serviceauth.adapter.input.web.dto.request.OrganizationTokenRequest
import org.stuvvion.management.serviceauth.adapter.input.web.dto.response.OAuthTokenResponse
import org.stuvvion.management.serviceauth.application.port.input.IssueOrganizationToken
import org.stuvvion.management.shared.adapter.input.web.RequestContext
import org.stuvvion.management.shared.domain.model.ActorType

/** Requires the scope `organization-tokens:issue`, granted one by one to service accounts. Every token is audited. */
@RestController
@RequestMapping("/api/v1/service/organization-tokens")
class OrganizationTokenController(private val issuer: IssueOrganizationToken) {

    @PostMapping
    suspend fun issue(
        @AuthenticationPrincipal jwt: Jwt, @RequestBody body: OrganizationTokenRequest, @RequestHeader(value = "X-Correlation-Id", required = false) correlation: String?,
    ): ResponseEntity<OAuthTokenResponse> {
        val actor = RequestContext.actor(jwt)
        // An organization token cannot be used to obtain another one.
        if (actor.type != ActorType.SERVICE || jwt.hasClaim("org_id")) throw ResponseStatusException(HttpStatus.FORBIDDEN, "service account required")
        val token = issuer.issue(actor.id, body.organizationId, RequestContext.correlationId(correlation)) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "not found")
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store").body(OAuthTokenResponse(token.accessToken, "Bearer", token.expiresInSeconds, ""))
    }
}
