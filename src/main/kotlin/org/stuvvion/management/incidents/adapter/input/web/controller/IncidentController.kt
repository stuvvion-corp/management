package org.stuvvion.management.incidents.adapter.input.web.controller

import jakarta.validation.Valid
import java.net.URI
import java.util.UUID
import org.springframework.http.ResponseEntity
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
import org.stuvvion.management.incidents.adapter.input.web.dto.request.AssignIncidentRequest
import org.stuvvion.management.incidents.adapter.input.web.dto.request.CommentIncidentRequest
import org.stuvvion.management.incidents.adapter.input.web.dto.request.CreateIncidentRequest
import org.stuvvion.management.incidents.adapter.input.web.dto.request.TransitionIncidentRequest
import org.stuvvion.management.incidents.adapter.input.web.dto.response.IncidentDetailResponse
import org.stuvvion.management.incidents.adapter.input.web.dto.response.IncidentEventResponse
import org.stuvvion.management.incidents.adapter.input.web.dto.response.IncidentPageResponse
import org.stuvvion.management.incidents.adapter.input.web.dto.response.IncidentResponse
import org.stuvvion.management.incidents.adapter.input.web.mapper.toResponse
import org.stuvvion.management.incidents.application.command.CreateIncidentCommand
import org.stuvvion.management.incidents.application.port.input.AssignIncident
import org.stuvvion.management.incidents.application.port.input.CommentIncident
import org.stuvvion.management.incidents.application.port.input.CreateIncident
import org.stuvvion.management.incidents.application.port.input.GetIncident
import org.stuvvion.management.incidents.application.port.input.ListIncidents
import org.stuvvion.management.incidents.application.port.input.TransitionIncident
import org.stuvvion.management.incidents.application.query.IncidentCursor
import org.stuvvion.management.incidents.application.query.ListIncidentsQuery
import org.stuvvion.management.incidents.domain.model.IncidentStatus
import org.stuvvion.management.shared.adapter.input.web.CursorCodec
import org.stuvvion.management.shared.adapter.input.web.RequestContext

@RestController
@RequestMapping("/api/v1/platform/incidents")
class IncidentController(
    private val createIncident: CreateIncident,
    private val getIncident: GetIncident,
    private val listIncidents: ListIncidents,
    private val assignIncident: AssignIncident,
    private val transitionIncident: TransitionIncident,
    private val commentIncident: CommentIncident,
) {
    @PostMapping
    suspend fun create(
        @Valid @RequestBody body: CreateIncidentRequest, @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): ResponseEntity<IncidentResponse> {
        val created = createIncident.create(
            CreateIncidentCommand(body.title!!, body.description, body.severity!!, body.appKey, body.organizationId),
            RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
        )
        return ResponseEntity.created(URI.create("/api/v1/platform/incidents/${created.id}")).body(created.toResponse())
    }

    @GetMapping("/{id}")
    suspend fun get(@PathVariable id: UUID): IncidentDetailResponse = getIncident.get(id).toResponse()

    @GetMapping
    suspend fun list(
        @RequestParam(required = false) status: IncidentStatus?,
        @RequestParam(required = false) assignedTo: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "50") limit: Int,
    ): IncidentPageResponse {
        val decoded = cursor?.let { CursorCodec.decode(it) }?.let { IncidentCursor(it.first, it.second) }
        val page = listIncidents.list(ListIncidentsQuery(status, assignedTo, decoded, limit))
        return IncidentPageResponse(page.items.map { it.toResponse() }, page.next?.let { CursorCodec.encode(it.createdAt, it.id) })
    }

    @PostMapping("/{id}/assign")
    suspend fun assign(
        @PathVariable id: UUID, @Valid @RequestBody body: AssignIncidentRequest, @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): IncidentResponse = assignIncident.assign(
        id, body.assignee!!, body.expectedVersion!!, RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
    ).toResponse()

    @PostMapping("/{id}/transition")
    suspend fun transition(
        @PathVariable id: UUID, @Valid @RequestBody body: TransitionIncidentRequest, @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): IncidentResponse = transitionIncident.transition(
        id, body.status!!, body.note, body.expectedVersion!!, RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
    ).toResponse()

    @PostMapping("/{id}/comments")
    suspend fun comment(
        @PathVariable id: UUID, @Valid @RequestBody body: CommentIncidentRequest, @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): ResponseEntity<IncidentEventResponse> =
        ResponseEntity.status(201).body(
            commentIncident.comment(id, body.body!!, RequestContext.actor(jwt), RequestContext.correlationId(correlationId)).toResponse(),
        )
}
