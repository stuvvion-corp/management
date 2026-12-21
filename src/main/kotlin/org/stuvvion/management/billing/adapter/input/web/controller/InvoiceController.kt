package org.stuvvion.management.billing.adapter.input.web.controller

import java.util.UUID
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.billing.adapter.input.web.dto.response.InvoicePageResponse
import org.stuvvion.management.billing.adapter.input.web.dto.response.InvoiceResponse
import org.stuvvion.management.billing.adapter.input.web.mapper.toResponse
import org.stuvvion.management.billing.application.port.input.QueryInvoices
import org.stuvvion.management.billing.domain.model.BillingCaller
import org.stuvvion.management.shared.adapter.input.web.CursorCodec
import org.stuvvion.management.shared.adapter.input.web.RequestContext
import org.stuvvion.management.shared.adapter.input.web.TokenClaims
import org.stuvvion.management.shared.domain.model.ActorType

@RestController
class InvoiceController(private val query: QueryInvoices) {
    @GetMapping("/api/v1/organizations/{id}/invoices")
    suspend fun list(
        @AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID,
        @RequestParam(defaultValue = "50") limit: Int, @RequestParam(required = false) cursor: String?,
    ): InvoicePageResponse {
        val page = query.list(caller(jwt), id, cursor?.let { CursorCodec.decode(it) }, limit)
        return InvoicePageResponse(page.items.map { it.toResponse() }, page.nextCursor?.let { CursorCodec.encode(it.first, it.second) })
    }

    @GetMapping("/api/v1/organizations/{id}/invoices/{invoiceId}")
    suspend fun get(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @PathVariable invoiceId: UUID): InvoiceResponse =
        query.get(caller(jwt), id, invoiceId).toResponse()

    private fun caller(jwt: Jwt): BillingCaller = when {
        ("invoices:read:platform" in TokenClaims.scopes(jwt) || RequestContext.hasScope(jwt, "invoices:read:platform")) -> BillingCaller.Platform
        RequestContext.actor(jwt).type == ActorType.PLATFORM_USER -> BillingCaller.Tenant(TokenClaims.organizationId(jwt))
        else -> throw TokenClaims.forbidden()
    }
}