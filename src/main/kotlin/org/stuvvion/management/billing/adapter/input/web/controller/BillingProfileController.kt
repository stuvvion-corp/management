package org.stuvvion.management.billing.adapter.input.web.controller

import jakarta.validation.Valid
import java.util.UUID
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.billing.adapter.input.web.dto.request.BillingProfileRequest
import org.stuvvion.management.billing.adapter.input.web.dto.response.BillingProfileResponse
import org.stuvvion.management.billing.adapter.input.web.mapper.toResponse
import org.stuvvion.management.billing.application.port.input.ManageBillingProfile
import org.stuvvion.management.billing.domain.model.BillingCaller
import org.stuvvion.management.billing.domain.model.TaxBuyer
import org.stuvvion.management.billing.domain.model.TaxIdType
import org.stuvvion.management.shared.adapter.input.web.RequestContext
import org.stuvvion.management.shared.adapter.input.web.TokenClaims

/** Datos fiscales del cliente: a quién se emite la factura electrónica de lo que paga a STUVVION. */
@RestController
class BillingProfileController(private val profiles: ManageBillingProfile) {
    @GetMapping("/api/v1/organizations/{id}/billing-profile")
    suspend fun get(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID) =
        BillingProfileResponse(profiles.required, profiles.find(billingReader(jwt), id)?.toResponse())

    @PutMapping("/api/v1/organizations/{id}/billing-profile")
    suspend fun save(
        @AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @Valid @RequestBody b: BillingProfileRequest,
        @RequestHeader("X-Correlation-Id", required = false) corr: String?,
    ): BillingProfileResponse {
        val buyer = TaxBuyer.of(TaxIdType.valueOf(b.idType), b.idNumber, b.legalName, b.address, b.email)
        val saved = profiles.save(BillingCaller.Tenant(TokenClaims.organizationId(jwt)), id, buyer, RequestContext.actor(jwt), RequestContext.correlationId(corr))
        return BillingProfileResponse(profiles.required, saved.toResponse())
    }
}
