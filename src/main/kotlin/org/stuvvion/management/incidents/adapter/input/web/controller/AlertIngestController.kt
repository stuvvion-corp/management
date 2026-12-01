package org.stuvvion.management.incidents.adapter.input.web.controller

import jakarta.validation.Valid
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.incidents.adapter.input.web.dto.request.AlertmanagerWebhookRequest
import org.stuvvion.management.incidents.adapter.input.web.dto.response.AlertIngestResponse
import org.stuvvion.management.incidents.adapter.input.web.mapper.toCommand
import org.stuvvion.management.incidents.application.port.input.IngestAlerts
import org.stuvvion.management.shared.adapter.input.web.RequestContext

/** Receptor del webhook de Alertmanager. Se protege con OAuth2 client_credentials (scope `incidents:ingest`), no con secretos en la URL. */
@RestController
@RequestMapping("/api/v1/incidents")
class AlertIngestController(private val ingestAlerts: IngestAlerts) {
    @PostMapping("/alerts")
    suspend fun ingest(
        @Valid @RequestBody body: AlertmanagerWebhookRequest, @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): AlertIngestResponse {
        val result = ingestAlerts.ingest(
            body.alerts.orEmpty().map { it.toCommand() }, RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
        )
        return AlertIngestResponse(result.created, result.updated, result.ignored)
    }
}
