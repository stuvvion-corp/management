package org.stuvvion.management.entitlements.adapter.input.web.controller

import java.time.Clock
import java.time.Duration
import java.util.UUID
import org.springframework.http.CacheControl
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.entitlements.adapter.input.web.dto.response.EntitlementsResponse
import org.stuvvion.management.entitlements.adapter.input.web.mapper.toResponse
import org.stuvvion.management.entitlements.application.port.input.GetEffectiveEntitlements
import org.stuvvion.management.entitlements.domain.model.Caller
import org.stuvvion.management.shared.adapter.input.web.RequestContext
import org.stuvvion.management.shared.adapter.input.web.TokenClaims
import org.stuvvion.management.shared.domain.model.ActorType

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/entitlements")
class EntitlementController(private val entitlements: GetEffectiveEntitlements, private val clock: Clock) {

    @GetMapping
    suspend fun get(
        @PathVariable organizationId: UUID,
        @RequestParam(required = false) appKey: String?,
        @RequestHeader(HttpHeaders.IF_NONE_MATCH, required = false) ifNoneMatch: String?,
        @AuthenticationPrincipal jwt: Jwt,
    ): ResponseEntity<EntitlementsResponse> {
        val result = entitlements.get(caller(jwt), organizationId, appKey)
        val maxAge = Duration.between(clock.instant(), result.validUntil).coerceAtLeast(Duration.ZERO)
        val headers = HttpHeaders().apply {
            eTag = result.etag
            cacheControl = CacheControl.maxAge(maxAge).cachePrivate().headerValue
        }
        if (ifNoneMatch == result.etag) return ResponseEntity.status(HttpStatus.NOT_MODIFIED).headers(headers).build()
        return ResponseEntity.ok().headers(headers).body(result.toResponse())
    }

    private fun caller(jwt: Jwt): Caller = when {
        ("entitlements:read:platform" in TokenClaims.scopes(jwt) || RequestContext.hasScope(jwt, "entitlements:read:platform")) -> Caller.Platform
        RequestContext.actor(jwt).type == ActorType.SERVICE -> Caller.Service(TokenClaims.appKey(jwt))
        else -> Caller.Tenant(TokenClaims.organizationId(jwt))
    }
}