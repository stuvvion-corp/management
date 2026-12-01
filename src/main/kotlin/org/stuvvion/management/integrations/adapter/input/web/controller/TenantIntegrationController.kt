package org.stuvvion.management.integrations.adapter.input.web.controller

import jakarta.validation.Valid
import java.net.URI
import java.util.UUID
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.integrations.adapter.input.web.dto.request.ConfirmPaymentRequest
import org.stuvvion.management.integrations.adapter.input.web.dto.request.CreateIntegrationRequest
import org.stuvvion.management.integrations.adapter.input.web.dto.request.ExpectedVersionRequest
import org.stuvvion.management.integrations.adapter.input.web.dto.request.SetConfigRefRequest
import org.stuvvion.management.integrations.adapter.input.web.dto.response.CatalogEntryResponse
import org.stuvvion.management.integrations.adapter.input.web.dto.response.InstallPageResponse
import org.stuvvion.management.integrations.adapter.input.web.dto.response.InstallResponse
import org.stuvvion.management.integrations.adapter.input.web.dto.response.IntegrationResponse
import org.stuvvion.management.integrations.adapter.input.web.mapper.toResponse
import org.stuvvion.management.integrations.application.command.CreateIntegrationCommand
import org.stuvvion.management.integrations.application.port.input.BrowseCatalog
import org.stuvvion.management.integrations.application.port.input.CreateIntegration
import org.stuvvion.management.integrations.application.port.input.ListInstalls
import org.stuvvion.management.integrations.application.port.input.ListPlatformIntegrations
import org.stuvvion.management.integrations.application.port.input.ManageInstall
import org.stuvvion.management.integrations.application.port.input.RequestInstall
import org.stuvvion.management.integrations.application.port.input.RetireIntegration
import org.stuvvion.management.integrations.application.query.InstallCursor
import org.stuvvion.management.integrations.application.query.ListInstallsQuery
import org.stuvvion.management.integrations.domain.model.InstallStatus
import org.stuvvion.management.shared.adapter.input.web.CursorCodec
import org.stuvvion.management.shared.adapter.input.web.RequestContext
import org.stuvvion.management.shared.adapter.input.web.TokenClaims

/** Lo consume cada APLICACIÓN en nombre de su tenant: organización y aplicación salen del token, nunca del cuerpo ni de la URL. */
@RestController
@RequestMapping("/api/v1/integrations")
class TenantIntegrationController(
    private val browseCatalog: BrowseCatalog,
    private val requestInstall: RequestInstall,
    private val manageInstall: ManageInstall,
    private val listInstalls: ListInstalls,
) {
    @GetMapping
    suspend fun catalog(@AuthenticationPrincipal jwt: Jwt): List<CatalogEntryResponse> =
        browseCatalog.browse(TokenClaims.organizationId(jwt), TokenClaims.appKey(jwt)).map { it.toResponse() }

    @PostMapping("/{key}/installs")
    suspend fun install(
        @PathVariable key: String, @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): ResponseEntity<InstallResponse> {
        val install = requestInstall.request(
            key, TokenClaims.organizationId(jwt), TokenClaims.appKey(jwt), RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
        )
        return ResponseEntity.created(URI.create("/api/v1/integrations/installs/${install.id}")).body(install.toResponse())
    }

    @GetMapping("/installs")
    suspend fun installs(
        @AuthenticationPrincipal jwt: Jwt,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "50") limit: Int,
    ): InstallPageResponse {
        val decoded = cursor?.let { CursorCodec.decode(it) }?.let { InstallCursor(it.first, it.second) }
        val page = listInstalls.list(ListInstallsQuery(TokenClaims.organizationId(jwt), null, decoded, limit))
        return InstallPageResponse(page.items.map { it.toResponse() }, page.next?.let { CursorCodec.encode(it.createdAt, it.id) })
    }

    @PostMapping("/installs/{id}/disable")
    suspend fun disable(
        @PathVariable id: UUID, @Valid @RequestBody body: ExpectedVersionRequest, @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): InstallResponse = manageInstall.disable(
        id, TokenClaims.organizationId(jwt), body.expectedVersion!!, RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
    ).toResponse()

    @PutMapping("/installs/{id}/config")
    suspend fun configure(
        @PathVariable id: UUID, @Valid @RequestBody body: SetConfigRefRequest, @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): InstallResponse = manageInstall.setConfigRef(
        id, TokenClaims.organizationId(jwt), body.configRef, body.expectedVersion!!, RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
    ).toResponse()
}
