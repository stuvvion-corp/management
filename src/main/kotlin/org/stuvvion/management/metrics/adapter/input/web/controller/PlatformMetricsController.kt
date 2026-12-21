package org.stuvvion.management.metrics.adapter.input.web.controller

import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import org.stuvvion.management.metrics.adapter.input.web.dto.PlatformMetricsResponse
import org.stuvvion.management.metrics.adapter.input.web.dto.toResponse
import org.stuvvion.management.metrics.application.port.input.GetPlatformMetrics
import org.stuvvion.management.metrics.domain.model.MetricsSection
import org.stuvvion.management.shared.adapter.input.web.TokenClaims

@RestController
@RequestMapping("/api/v1/platform/metrics")
class PlatformMetricsController(private val metrics: GetPlatformMetrics) {

    /** One call replaces the dashboard's per-organization fan-out. Each section needs its own scope; with none of them the request is 403. */
    @GetMapping("/summary")
    suspend fun summary(@AuthenticationPrincipal jwt: Jwt, @RequestParam(required = false) period: String?): PlatformMetricsResponse {
        val scopes = TokenClaims.scopes(jwt) + org.stuvvion.management.shared.adapter.input.web.RequestContext.roleScopes(jwt)
        val sections = buildSet {
            if ("organizations:read" in scopes) add(MetricsSection.ORGANIZATIONS)
            if ("subscriptions:read" in scopes) add(MetricsSection.SUBSCRIPTIONS)
            if ("billing:read" in scopes) { add(MetricsSection.BILLING); add(MetricsSection.PAYMENTS) }
            if ("usage:read:platform" in scopes) add(MetricsSection.USAGE)
        }
        if (sections.isEmpty()) throw ResponseStatusException(HttpStatus.FORBIDDEN, "forbidden")
        return metrics.get(period, sections).toResponse()
    }
}
