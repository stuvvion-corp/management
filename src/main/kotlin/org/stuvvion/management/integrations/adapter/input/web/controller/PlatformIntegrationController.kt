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

@RestController
@RequestMapping("/api/v1/platform")
class PlatformIntegrationController(
    private val createIntegration: CreateIntegration,
    private val listIntegrations: ListPlatformIntegrations,
    private val retireIntegration: RetireIntegration,
    private val manageInstall: ManageInstall,
    private val listInstalls: ListInstalls,
) {
    @PostMapping("/integrations")
    suspend fun create(
        @Valid @RequestBody body: CreateIntegrationRequest, @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): ResponseEntity<IntegrationResponse> {
        val created = createIntegration.create(
            CreateIntegrationCommand(
                body.key!!, body.name!!, body.description, body.appKeys!!, body.pricingModel!!, body.currency!!,
                body.activationFeeMinor ?: 0, body.recurringFeeMinor ?: 0, body.usageUnit, body.usagePriceMinor ?: 0, body.includedUnits ?: 0,
                body.entitlementKey,
            ),
            RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
        )
        return ResponseEntity.created(URI.create("/api/v1/platform/integrations/${created.key}")).body(created.toResponse())
    }

    @GetMapping("/integrations")
    suspend fun list(): List<IntegrationResponse> = listIntegrations.list().map { it.toResponse() }

    @PostMapping("/integrations/{key}/retire")
    suspend fun retire(
        @PathVariable key: String, @Valid @RequestBody body: ExpectedVersionRequest, @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): IntegrationResponse = retireIntegration.retire(
        key, body.expectedVersion!!, RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
    ).toResponse()

    @GetMapping("/integration-installs")
    suspend fun installs(
        @RequestParam(required = false) organizationId: UUID?,
        @RequestParam(required = false) status: InstallStatus?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "50") limit: Int,
    ): InstallPageResponse {
        val decoded = cursor?.let { CursorCodec.decode(it) }?.let { InstallCursor(it.first, it.second) }
        val page = listInstalls.list(ListInstallsQuery(organizationId, status, decoded, limit))
        return InstallPageResponse(page.items.map { it.toResponse() }, page.next?.let { CursorCodec.encode(it.createdAt, it.id) })
    }

    @PostMapping("/integration-installs/{id}/confirm-payment")
    suspend fun confirmPayment(
        @PathVariable id: UUID, @Valid @RequestBody body: ConfirmPaymentRequest, @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): InstallResponse = manageInstall.confirmPayment(
        id, body.reference!!, body.expectedVersion!!, RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
    ).toResponse()

    @PostMapping("/integration-installs/{id}/reject")
    suspend fun reject(
        @PathVariable id: UUID, @Valid @RequestBody body: ExpectedVersionRequest, @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): InstallResponse = manageInstall.reject(
        id, body.expectedVersion!!, RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
    ).toResponse()

    @PostMapping("/integration-installs/{id}/disable")
    suspend fun disable(
        @PathVariable id: UUID, @Valid @RequestBody body: ExpectedVersionRequest, @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): InstallResponse = manageInstall.disable(
        id, null, body.expectedVersion!!, RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
    ).toResponse()
}
