package org.stuvvion.management.usage.adapter.input.web.controller

import jakarta.validation.Valid
import java.util.UUID
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.shared.adapter.input.web.RequestContext
import org.stuvvion.management.shared.adapter.input.web.TokenClaims
import org.stuvvion.management.shared.domain.model.ActorType
import org.stuvvion.management.usage.adapter.input.web.dto.request.IngestUsageRequest
import org.stuvvion.management.usage.adapter.input.web.dto.response.IngestUsageResponse
import org.stuvvion.management.usage.adapter.input.web.dto.response.MetricUsageResponse
import org.stuvvion.management.usage.adapter.input.web.dto.response.RejectedEventResponse
import org.stuvvion.management.usage.adapter.input.web.dto.response.UsageDiscrepancyResponse
import org.stuvvion.management.usage.adapter.input.web.dto.response.UsageSummaryResponse
import org.stuvvion.management.usage.application.command.UsageEventCommand
import org.stuvvion.management.usage.application.port.input.GetUsageSummary
import org.stuvvion.management.usage.application.port.input.IngestUsage
import org.stuvvion.management.usage.application.port.input.ReconcileUsage
import org.stuvvion.management.usage.domain.model.UsageCaller
import org.stuvvion.management.usage.domain.service.UsageRules

@RestController
class UsageController(
    private val ingest: IngestUsage,
    private val summary: GetUsageSummary,
    private val reconcile: ReconcileUsage,
) {
    @PostMapping("/api/v1/usage/events")
    suspend fun ingest(@AuthenticationPrincipal jwt: Jwt, @Valid @RequestBody body: IngestUsageRequest): IngestUsageResponse {
        val cmds = body.events.map {
            UsageEventCommand(it.eventId, it.organizationId, it.appKey, it.metric, it.kind, it.quantity, it.unit,
                it.occurredAt, it.correctsEventId, it.correlationId, it.schemaVersion)
        }
        val r = ingest.ingest(TokenClaims.appKey(jwt), cmds, RequestContext.actor(jwt))
        return IngestUsageResponse(r.accepted, r.duplicates, r.rejected.map { RejectedEventResponse(it.index, it.eventId, it.code.name) })
    }

    @GetMapping("/api/v1/organizations/{id}/usage")
    suspend fun usage(
        @AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID,
        @RequestParam appKey: String, @RequestParam period: String,
    ): UsageSummaryResponse {
        val caller = when {
            ("usage:read:platform" in TokenClaims.scopes(jwt) || RequestContext.hasScope(jwt, "usage:read:platform")) -> UsageCaller.Platform
            RequestContext.actor(jwt).type == ActorType.SERVICE -> UsageCaller.Service(TokenClaims.appKey(jwt))
            else -> UsageCaller.Tenant(TokenClaims.organizationId(jwt))
        }
        val s = summary.summary(caller, id, appKey, UsageRules.parsePeriod(period))
        return UsageSummaryResponse(s.organizationId, s.appKey, s.period,
            s.metrics.map { MetricUsageResponse(it.metric, it.unit, it.quantity, it.included, it.overage) })
    }

    @GetMapping("/api/v1/platform/usage/reconciliation")
    suspend fun reconciliation(@RequestParam period: String): List<UsageDiscrepancyResponse> =
        reconcile.reconcile(UsageRules.parsePeriod(period))
            .map { UsageDiscrepancyResponse(it.organizationId, it.appKey, it.metric, it.eventsSum, it.aggregate) }
}