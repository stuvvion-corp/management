package org.stuvvion.management.integrations.adapter.input.web.controller

import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.integrations.adapter.input.web.dto.response.InstallEventPageResponse
import org.stuvvion.management.integrations.adapter.input.web.mapper.toResponse
import org.stuvvion.management.integrations.application.port.input.ListInstallEvents
import org.stuvvion.management.integrations.application.query.InstallEventCursor
import org.stuvvion.management.shared.adapter.input.web.CursorCodec
import org.stuvvion.management.shared.adapter.input.web.TokenClaims

/**
 * Lectura incremental de eventos de ciclo de vida por la APLICACIÓN (token de servicio con `integrations:events:read`).
 * La app solo ve los eventos de SU `app_key`. Guarda el `nextCursor` y consulta periódicamente (p. ej. cada 30-60 s).
 */
@RestController
@RequestMapping("/api/v1/integrations/events")
class IntegrationEventController(private val listEvents: ListInstallEvents) {
    @GetMapping
    suspend fun events(
        @AuthenticationPrincipal jwt: Jwt,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "100") limit: Int,
    ): InstallEventPageResponse {
        val decoded = cursor?.let { CursorCodec.decode(it) }?.let { InstallEventCursor(it.first, it.second) }
        val page = listEvents.list(TokenClaims.appKey(jwt), decoded, limit)
        return InstallEventPageResponse(page.items.map { it.toResponse() }, page.next?.let { CursorCodec.encode(it.createdAt, it.id) })
    }
}
