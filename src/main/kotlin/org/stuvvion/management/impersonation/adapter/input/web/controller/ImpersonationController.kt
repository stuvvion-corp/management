package org.stuvvion.management.impersonation.adapter.input.web.controller

import jakarta.validation.Valid
import java.net.URI
import java.util.UUID
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.impersonation.adapter.input.web.dto.request.StartImpersonationRequest
import org.stuvvion.management.impersonation.adapter.input.web.dto.response.ImpersonationPageResponse
import org.stuvvion.management.impersonation.adapter.input.web.dto.response.ImpersonationSessionResponse
import org.stuvvion.management.impersonation.adapter.input.web.dto.response.StartedImpersonationResponse
import org.stuvvion.management.impersonation.adapter.input.web.mapper.toResponse
import org.stuvvion.management.impersonation.application.command.StartImpersonationCommand
import org.stuvvion.management.impersonation.application.port.input.EndImpersonation
import org.stuvvion.management.impersonation.application.port.input.GetImpersonation
import org.stuvvion.management.impersonation.application.port.input.ListImpersonations
import org.stuvvion.management.impersonation.application.port.input.StartImpersonation
import org.stuvvion.management.impersonation.application.query.ImpersonationCursor
import org.stuvvion.management.impersonation.application.query.ListImpersonationsQuery
import org.stuvvion.management.shared.adapter.input.web.CursorCodec
import org.stuvvion.management.shared.adapter.input.web.RequestContext

@RestController
@RequestMapping("/api/v1/platform/impersonations")
class ImpersonationController(
    private val startImpersonation: StartImpersonation,
    private val endImpersonation: EndImpersonation,
    private val getImpersonation: GetImpersonation,
    private val listImpersonations: ListImpersonations,
) {
    @PostMapping
    suspend fun start(
        @Valid @RequestBody body: StartImpersonationRequest,
        @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("User-Agent", required = false) userAgent: String?,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): ResponseEntity<StartedImpersonationResponse> {
        val started = startImpersonation.start(
            StartImpersonationCommand(body.targetUserId!!, body.organizationId!!, body.appKey!!, body.reason!!, body.durationMinutes, body.approvalId, userAgent),
            RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
        )
        return ResponseEntity.created(URI.create("/api/v1/platform/impersonations/${started.session.id}"))
            .header("Cache-Control", "no-store")
            .body(StartedImpersonationResponse(started.session.toResponse(), started.grantToken))
    }

    @PostMapping("/{id}/end")
    suspend fun end(
        @PathVariable id: UUID,
        @AuthenticationPrincipal jwt: Jwt,
        authentication: Authentication,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): ImpersonationSessionResponse {
        val canRevokeOthers = authentication.authorities.any { it.authority == "SCOPE_impersonation:revoke" }
        return endImpersonation.end(id, RequestContext.actor(jwt), canRevokeOthers, RequestContext.correlationId(correlationId)).toResponse()
    }

    @GetMapping("/{id}")
    suspend fun get(@PathVariable id: UUID): ImpersonationSessionResponse = getImpersonation.get(id).toResponse()

    @GetMapping
    suspend fun list(
        @RequestParam(required = false) organizationId: UUID?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "50") limit: Int,
    ): ImpersonationPageResponse {
        val decoded = cursor?.let { CursorCodec.decode(it) }?.let { ImpersonationCursor(it.first, it.second) }
        val page = listImpersonations.list(ListImpersonationsQuery(organizationId, decoded, limit))
        return ImpersonationPageResponse(page.items.map { it.toResponse() }, page.next?.let { CursorCodec.encode(it.startedAt, it.id) })
    }
}
