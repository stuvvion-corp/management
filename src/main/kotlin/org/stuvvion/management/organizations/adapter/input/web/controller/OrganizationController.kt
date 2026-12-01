package org.stuvvion.management.organizations.adapter.input.web.controller

import jakarta.validation.Valid
import java.net.URI
import java.util.UUID
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.organizations.adapter.input.web.dto.request.ChangeStatusRequest
import org.stuvvion.management.organizations.adapter.input.web.dto.request.CreateOrganizationRequest
import org.stuvvion.management.organizations.adapter.input.web.dto.response.OrganizationPageResponse
import org.stuvvion.management.organizations.adapter.input.web.dto.response.OrganizationResponse
import org.stuvvion.management.organizations.adapter.input.web.mapper.toResponse
import org.stuvvion.management.organizations.application.command.CreateOrganizationCommand
import org.stuvvion.management.organizations.application.port.input.ChangeOrganizationStatus
import org.stuvvion.management.organizations.application.port.input.CreateOrganization
import org.stuvvion.management.organizations.application.port.input.GetOrganization
import org.stuvvion.management.organizations.application.port.input.ListOrganizations
import org.stuvvion.management.organizations.application.query.ListOrganizationsQuery
import org.stuvvion.management.organizations.application.query.OrganizationCursor
import org.stuvvion.management.organizations.domain.model.OrganizationStatus
import org.stuvvion.management.shared.adapter.input.web.CursorCodec
import org.stuvvion.management.shared.adapter.input.web.RequestContext

@RestController
@RequestMapping("/api/v1/organizations")
class OrganizationController(
    private val createOrganization: CreateOrganization,
    private val getOrganization: GetOrganization,
    private val listOrganizations: ListOrganizations,
    private val changeStatus: ChangeOrganizationStatus,
) {
    @PostMapping
    suspend fun create(
        @Valid @RequestBody body: CreateOrganizationRequest,
        @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): ResponseEntity<OrganizationResponse> {
        val created = createOrganization.create(
            CreateOrganizationCommand(body.slug, body.name),
            RequestContext.actor(jwt),
            RequestContext.correlationId(correlationId),
        )
        return ResponseEntity.created(URI.create("/api/v1/organizations/${created.id}")).body(created.toResponse())
    }

    @GetMapping("/{id}")
    suspend fun get(@PathVariable id: UUID): OrganizationResponse = getOrganization.get(id).toResponse()

    @GetMapping
    suspend fun list(
        @RequestParam(required = false) status: OrganizationStatus?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "50") limit: Int,
    ): OrganizationPageResponse {
        val decoded = cursor?.let { CursorCodec.decode(it) }?.let { OrganizationCursor(it.first, it.second) }
        val page = listOrganizations.list(ListOrganizationsQuery(status, decoded, limit))
        return OrganizationPageResponse(
            page.items.map { it.toResponse() },
            page.next?.let { CursorCodec.encode(it.createdAt, it.id) },
        )
    }

    @PatchMapping("/{id}/status")
    suspend fun changeStatus(
        @PathVariable id: UUID,
        @Valid @RequestBody body: ChangeStatusRequest,
        @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): OrganizationResponse =
        changeStatus.change(
            id,
            body.status!!,
            body.expectedVersion!!,
            RequestContext.actor(jwt),
            RequestContext.correlationId(correlationId),
        ).toResponse()
}