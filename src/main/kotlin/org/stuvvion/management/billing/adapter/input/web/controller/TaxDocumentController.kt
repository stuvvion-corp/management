package org.stuvvion.management.billing.adapter.input.web.controller

import java.util.UUID
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.billing.adapter.input.web.dto.response.TaxDocumentAdminResponse
import org.stuvvion.management.billing.adapter.input.web.dto.response.TaxDocumentResponse
import org.stuvvion.management.billing.adapter.input.web.mapper.toAdminResponse
import org.stuvvion.management.billing.adapter.input.web.mapper.toResponse
import org.stuvvion.management.billing.application.port.input.ManageTaxDocuments
import org.stuvvion.management.billing.application.port.input.QueryTaxDocuments
import org.stuvvion.management.billing.domain.model.TaxDocumentStatus
import org.stuvvion.management.shared.adapter.input.web.RequestContext
import org.stuvvion.management.shared.domain.exception.InvalidInputException

/** Facturas electrónicas (SRI) de los cobros de STUVVION: las ve el cliente y las sigue el equipo de facturación. */
@RestController
class TaxDocumentController(private val query: QueryTaxDocuments, private val manage: ManageTaxDocuments) {
    @GetMapping("/api/v1/organizations/{id}/tax-documents")
    suspend fun list(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): List<TaxDocumentResponse> =
        query.list(billingReader(jwt), id).map { it.toResponse() }

    @GetMapping("/api/v1/organizations/{id}/tax-documents/{invoiceId}/pdf", produces = [MediaType.APPLICATION_PDF_VALUE])
    suspend fun pdf(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @PathVariable invoiceId: UUID): ResponseEntity<ByteArray> =
        ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"factura-$invoiceId.pdf\"")
            .header(HttpHeaders.CACHE_CONTROL, "private, no-store").body(query.pdf(billingReader(jwt), id, invoiceId))

    @GetMapping("/api/v1/platform/billing/tax-documents")
    suspend fun listAll(@RequestParam(required = false) status: String?, @RequestParam(defaultValue = "50") limit: Int): List<TaxDocumentAdminResponse> {
        val filter = status?.let { s -> TaxDocumentStatus.entries.firstOrNull { it.name == s } ?: throw InvalidInputException("unknown status") }
        return manage.listByStatus(filter, limit).map { it.toAdminResponse() }
    }

    @PostMapping("/api/v1/platform/billing/tax-documents/{invoiceId}/emit")
    suspend fun emit(@AuthenticationPrincipal jwt: Jwt, @PathVariable invoiceId: UUID, @RequestHeader("X-Correlation-Id", required = false) corr: String?) =
        manage.emit(invoiceId, RequestContext.actor(jwt), RequestContext.correlationId(corr)).toAdminResponse()

    @PostMapping("/api/v1/platform/billing/tax-documents/{invoiceId}/reissue")
    suspend fun reissue(@AuthenticationPrincipal jwt: Jwt, @PathVariable invoiceId: UUID, @RequestHeader("X-Correlation-Id", required = false) corr: String?) =
        manage.reissue(invoiceId, RequestContext.actor(jwt), RequestContext.correlationId(corr)).toAdminResponse()

    @PostMapping("/api/v1/platform/billing/tax-documents/{invoiceId}/voided")
    suspend fun voided(@AuthenticationPrincipal jwt: Jwt, @PathVariable invoiceId: UUID, @RequestHeader("X-Correlation-Id", required = false) corr: String?) =
        manage.confirmVoided(invoiceId, RequestContext.actor(jwt), RequestContext.correlationId(corr)).toAdminResponse()
}
